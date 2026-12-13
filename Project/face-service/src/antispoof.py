"""
Passive CNN Face Anti-Spoofing Engine for BioFence.

Loads verified Apache-2.0 pretrained multi-scale MiniFASNet checkpoints:
  - 2.7_80x80_MiniFASNetV2.pth (scale 2.7x face context)
  - 4_0_0_80x80_MiniFASNetV1SE.pth (scale 4.0x face context)

Source attribution: minivision-ai/Silent-Face-Anti-Spoofing (Apache-2.0).
Class mapping: softmax index 1 = LIVE, indices 0 & 2 = SPOOF.
Outputs explicit 3-way classification: LIVE | SPOOF | UNCERTAIN.
"""

from collections import OrderedDict
import logging
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import cv2
import numpy as np
import torch
import torch.nn.functional as F

from src.config import (
    ANTISPOOF_FRAME_LIVE_RATIO,
    ANTISPOOF_LIVE_THRESHOLD,
    ANTISPOOF_SPOOF_THRESHOLD,
    ANTISPOOF_UNCERTAIN_STD_MAX,
    ANTISPOOF_V1SE_PATH,
    ANTISPOOF_V2_PATH,
)
from src.minifasnet import MiniFASNetV1SE, MiniFASNetV2

logger = logging.getLogger("antispoof")


def crop_context_patch(
    image_bgr: np.ndarray,
    bbox_xywh: Tuple[int, int, int, int],
    scale: float,
    out_w: int = 80,
    out_h: int = 80,
) -> Tuple[np.ndarray, float]:
    """
    Extract scale-expanded face+background patch required by MiniFASNet.
    Returns (resized_patch_bgr_80x80, achieved_context_scale).
    """
    src_h, src_w = image_bgr.shape[:2]
    x, y, box_w, box_h = bbox_xywh
    box_w = max(1, int(box_w))
    box_h = max(1, int(box_h))

    achieved_scale = min((src_h - 1) / float(box_h), min((src_w - 1) / float(box_w), float(scale)))
    achieved_scale = max(1.0, achieved_scale)

    new_width = box_w * achieved_scale
    new_height = box_h * achieved_scale
    center_x = x + box_w / 2.0
    center_y = y + box_h / 2.0

    left_top_x = center_x - new_width / 2.0
    left_top_y = center_y - new_height / 2.0
    right_bottom_x = center_x + new_width / 2.0
    right_bottom_y = center_y + new_height / 2.0

    if left_top_x < 0:
        right_bottom_x -= left_top_x
        left_top_x = 0.0
    if left_top_y < 0:
        right_bottom_y -= left_top_y
        left_top_y = 0.0
    if right_bottom_x > src_w - 1:
        left_top_x -= right_bottom_x - src_w + 1
        right_bottom_x = float(src_w - 1)
    if right_bottom_y > src_h - 1:
        left_top_y -= right_bottom_y - src_h + 1
        right_bottom_y = float(src_h - 1)

    x1 = max(0, int(left_top_x))
    y1 = max(0, int(left_top_y))
    x2 = min(src_w - 1, int(right_bottom_x))
    y2 = min(src_h - 1, int(right_bottom_y))

    crop = image_bgr[y1 : y2 + 1, x1 : x2 + 1]
    if crop.size == 0:
        crop = image_bgr
    resized = cv2.resize(crop, (out_w, out_h), interpolation=cv2.INTER_LINEAR)
    return resized, round(float(achieved_scale), 2)


class PassiveAntiSpoofEngine:
    """
    Thread-safe singleton wrapper managing loaded MiniFASNet CNN weights for passive
    frame-burst anti-spoofing (LIVE / SPOOF / UNCERTAIN).
    """

    def __init__(
        self,
        v2_path: Path = ANTISPOOF_V2_PATH,
        v1se_path: Path = ANTISPOOF_V1SE_PATH,
        device: Optional[str] = None,
    ):
        if device is None:
            self.device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
        else:
            self.device = torch.device(device)

        self.models: List[Dict[str, Any]] = []
        self.model_names: List[str] = []
        self.loaded = False
        self.license_name = "Apache-2.0 (minivision-ai/Silent-Face-Anti-Spoofing)"

        specs = [
            ("MiniFASNetV2_2.7x", Path(v2_path), MiniFASNetV2, 2.7),
            ("MiniFASNetV1SE_4.0x", Path(v1se_path), MiniFASNetV1SE, 4.0),
        ]

        for name, weight_path, builder, scale in specs:
            if not weight_path.exists():
                logger.warning("Passive anti-spoof checkpoint missing: %s", weight_path)
                continue
            try:
                state_dict = torch.load(str(weight_path), map_location=self.device)
                clean_sd = OrderedDict(
                    (k[7:] if k.startswith("module.") else k, v) for k, v in state_dict.items()
                )
                kshape = clean_sd["conv_6_dw.conv.weight"].shape
                conv6_kernel = (int(kshape[2]), int(kshape[3]))
                num_classes = int(clean_sd["prob.weight"].shape[0])

                net = builder(conv6_kernel=conv6_kernel, num_classes=num_classes).to(self.device)
                net.load_state_dict(clean_sd, strict=True)
                net.eval()

                self.models.append({
                    "name": name,
                    "net": net,
                    "scale": scale,
                    "path": str(weight_path),
                })
                self.model_names.append(name)
                logger.info(
                    "Loaded passive anti-spoof model %s (%s) on %s",
                    name,
                    weight_path.name,
                    self.device,
                )
            except Exception as exc:
                logger.error("Failed loading passive anti-spoof weights %s: %s", weight_path, exc)

        self.loaded = len(self.models) > 0

    def predict_frames(
        self,
        frames_bgr: List[np.ndarray],
        bboxes_xywh: List[Tuple[int, int, int, int]],
        optical_spoof_score: float = 0.0,
        dup_ratio: float = 0.0,
    ) -> Dict[str, Any]:
        """
        Run batched multi-scale passive CNN inference across aligned live camera frames.

        Returns dict with:
          - status: 'LIVE' | 'SPOOF' | 'UNCERTAIN'
          - confidence: float in [0.0, 1.0] (mean P(LIVE) for LIVE, P(SPOOF) for SPOOF)
          - live_probability: float mean P(LIVE)
          - spoof_probability: float mean P(SPOOF)
          - frame_live_probs: List[float]
          - min_context_scale: float
          - model_names: List[str]
        """
        if not self.loaded:
            return {
                "status": "UNCERTAIN",
                "confidence": 0.0,
                "live_probability": 0.0,
                "spoof_probability": 0.0,
                "frame_live_probs": [],
                "min_context_scale": 0.0,
                "model_names": [],
                "code": "ANTISPOOF_MODEL_UNAVAILABLE",
            }

        if not frames_bgr or len(frames_bgr) != len(bboxes_xywh):
            return {
                "status": "UNCERTAIN",
                "confidence": 0.0,
                "live_probability": 0.0,
                "spoof_probability": 0.0,
                "frame_live_probs": [],
                "min_context_scale": 0.0,
                "model_names": self.model_names,
                "code": "INSUFFICIENT_FRAMES",
            }

        num_frames = len(frames_bgr)
        prob_accumulator = np.zeros((num_frames, 3), dtype=np.float32)
        achieved_scales: List[float] = []

        for entry in self.models:
            patches = []
            for frame, bbox in zip(frames_bgr, bboxes_xywh):
                patch, sc = crop_context_patch(frame, bbox, entry["scale"], out_w=80, out_h=80)
                achieved_scales.append(sc)
                # Silent-Face preprocess: BGR [0..255] float32 CHW
                patches.append(patch.transpose((2, 0, 1)).astype(np.float32))

            batch_tensor = torch.from_numpy(np.stack(patches, axis=0)).to(self.device)
            with torch.inference_mode():
                logits = entry["net"](batch_tensor)
                probs = F.softmax(logits, dim=1).detach().cpu().numpy()
            prob_accumulator += probs

        mean_probs = prob_accumulator / float(len(self.models))
        frame_live_probs = [round(float(p[1]), 4) for p in mean_probs]
        mean_live = float(np.mean(frame_live_probs))
        std_live = float(np.std(frame_live_probs)) if num_frames > 1 else 0.0
        mean_spoof = float(max(0.0, 1.0 - mean_live))
        min_scale = min(achieved_scales) if achieved_scales else 1.0

        live_votes = sum(1 for p in frame_live_probs if p >= ANTISPOOF_LIVE_THRESHOLD)
        spoof_votes = sum(1 for p in frame_live_probs if p <= ANTISPOOF_SPOOF_THRESHOLD)
        frame_live_ratio = live_votes / float(num_frames)
        frame_spoof_ratio = spoof_votes / float(num_frames)

        # Decision aggregation (never accept UNCERTAIN as LIVE)
        if dup_ratio >= 0.70:
            status = "SPOOF"
            code = "STATIC_OR_REPLAYED"
            conf = round(max(mean_spoof, 0.85), 4)
        elif optical_spoof_score >= 0.70 and mean_live < 0.75:
            status = "SPOOF"
            code = "SCREEN_OPTICAL_SPOOF"
            conf = round(max(mean_spoof, optical_spoof_score), 4)
        elif mean_live <= ANTISPOOF_SPOOF_THRESHOLD or frame_spoof_ratio >= 0.60:
            status = "SPOOF"
            code = "CNN_SPOOF_DETECTED"
            conf = round(mean_spoof, 4)
        elif (
            mean_live >= ANTISPOOF_LIVE_THRESHOLD
            and frame_live_ratio >= ANTISPOOF_FRAME_LIVE_RATIO
            and std_live <= ANTISPOOF_UNCERTAIN_STD_MAX
            and optical_spoof_score < 0.70
        ):
            status = "LIVE"
            code = "OK"
            conf = round(mean_live, 4)
        else:
            status = "UNCERTAIN"
            if min_scale < 1.35:
                code = "INSUFFICIENT_FACE_CONTEXT"
            elif std_live > ANTISPOOF_UNCERTAIN_STD_MAX:
                code = "INCONSISTENT_FRAME_PREDICTIONS"
            else:
                code = "BORDERLINE_CONFIDENCE"
            conf = round(mean_live, 4)

        return {
            "status": status,
            "code": code,
            "confidence": conf,
            "live_probability": round(mean_live, 4),
            "spoof_probability": round(mean_spoof, 4),
            "frame_live_probs": frame_live_probs,
            "frame_live_ratio": round(frame_live_ratio, 3),
            "frame_std": round(std_live, 4),
            "min_context_scale": min_scale,
            "optical_spoof_score": round(float(optical_spoof_score), 3),
            "model_names": self.model_names,
            "license": self.license_name,
        }

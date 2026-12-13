"""
Passive CNN Liveness & Anti-Spoofing Engine for BioFence Biometric Gateway.

Replaces active facial challenges (LEFT/RIGHT/UP/BLINK) with fast passive multi-frame
CNN anti-spoofing (MiniFASNetV2 + MiniFASNetV1SE, Apache-2.0) combined with:
1. Single-face MediaPipe BlazeFace detection & face quality gating (blur, lighting, size)
2. Temporal deduplication against frozen/static frame injection
3. Passive frequency/bezel/gamut screen-replay signals
4. Batched FaceNet 512-dim embedding & intra-burst identity continuity check (when LIVE)
"""

import logging
import os
import time
from typing import Any, Dict, List, Optional

import cv2
import numpy as np

from src.config import (
    CROP_MARGIN,
    ENROLLMENT_BLUR_THRESHOLD,
    ENROLLMENT_MAX_BRIGHTNESS,
    ENROLLMENT_MIN_BRIGHTNESS,
    MIN_FACE_SIZE_PX,
    TARGET_CROP_SIZE,
)

logger = logging.getLogger("liveness")

CONTINUITY_MIN = float(os.environ.get("CONTINUITY_MIN", "0.70"))
PAS_MIN_FACE_RATIO = float(os.environ.get("PAS_MIN_FACE_RATIO", "0.025"))


def calculate_dhash(image_bgr: np.ndarray, hash_size: int = 8) -> int:
    """Compute difference hash (dHash) for fast frame deduplication."""
    resized = cv2.resize(image_bgr, (hash_size + 1, hash_size), interpolation=cv2.INTER_AREA)
    gray = cv2.cvtColor(resized, cv2.COLOR_BGR2GRAY)
    diff = gray[:, 1:] > gray[:, :-1]
    return sum([2 ** i for (i, v) in enumerate(diff.flatten()) if v])


def hamming_distance(h1: int, h2: int) -> int:
    """Hamming distance between two integer hashes."""
    return bin(h1 ^ h2).count("1")


def detect_moire_pattern(image_bgr: np.ndarray) -> float:
    """Detect screen replay moire frequency peaks using 2D FFT magnitude spectrum."""
    gray = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2GRAY)
    h, w = gray.shape
    if h < 32 or w < 32:
        return 0.0

    f = np.fft.fft2(gray)
    fshift = np.fft.fftshift(f)
    magnitude_spectrum = 20 * np.log(np.abs(fshift) + 1e-6)

    cy, cx = h // 2, w // 2
    r = min(cy, cx) // 4
    y, x = np.ogrid[:h, :w]
    mask = (x - cx) ** 2 + (y - cy) ** 2 > r ** 2

    high_freq_vals = magnitude_spectrum[mask]
    if len(high_freq_vals) == 0:
        return 0.0

    mean_val = np.mean(high_freq_vals)
    std_val = np.std(high_freq_vals)
    peak_count = np.sum(high_freq_vals > (mean_val + 2.5 * std_val))

    peak_ratio = peak_count / float(len(high_freq_vals))
    score = min(1.0, peak_ratio * 40.0)
    return round(float(score), 3)


def detect_bezel_and_screen_edges(image_bgr: np.ndarray) -> float:
    """Detect rectangular bezel or monitor borders surrounding the face."""
    gray = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2GRAY)
    edges = cv2.Canny(gray, 50, 150)
    lines = cv2.HoughLinesP(edges, 1, np.pi / 180, threshold=80, minLineLength=60, maxLineGap=10)
    if lines is None:
        return 0.0

    ortho_lines = 0
    for line in lines:
        x1, y1, x2, y2 = line[0]
        dx = abs(x2 - x1)
        dy = abs(y2 - y1)
        if dx < 3 or dy < 3:
            ortho_lines += 1

    score = min(1.0, ortho_lines / 15.0)
    return round(float(score), 3)


def detect_color_gamut_anomaly(image_bgr: np.ndarray) -> float:
    """Detect blue-channel excess typical of LCD/OLED screens."""
    b, g, r = cv2.split(image_bgr.astype(np.float32))
    total = b + g + r + 1e-6
    blue_ratio = np.mean(b / total)
    if blue_ratio > 0.35:
        score = min(1.0, (blue_ratio - 0.35) * 6.0)
        return round(float(score), 3)
    return 0.0


def compute_combined_spoof_score(face_crops: List[np.ndarray]) -> float:
    """Aggregate optical moire, bezel, and gamut heuristics across sample frames."""
    if not face_crops:
        return 0.0

    scores = []
    for crop in face_crops:
        m_score = detect_moire_pattern(crop)
        b_score = detect_bezel_and_screen_edges(crop)
        g_score = detect_color_gamut_anomaly(crop)
        combined = 0.45 * m_score + 0.35 * b_score + 0.20 * g_score
        scores.append(combined)

    return round(float(np.mean(scores)), 3)


class PassiveLivenessAnalyzer:
    """
    Passive CNN-based anti-spoofing and sequence quality/continuity verifier.
    Zero facial actions (no blink/head-turn prompts) required from the user.
    """

    def __init__(self, detector=None, facenet_extractor=None, antispoof_engine=None):
        self.detector = detector
        self.facenet_extractor = facenet_extractor
        self.antispoof_engine = antispoof_engine

    def analyze_sequence(
        self,
        frames_bgr: List[np.ndarray],
        timestamps_ms: Optional[List[int]] = None,
    ) -> Dict[str, Any]:
        """
        Execute passive multi-frame verification pipeline:
          1. Frame count check (5..20 frames)
          2. MediaPipe BlazeFace detection & quality gate (single face, size, blur, lighting)
          3. Temporal deduplication against identical/frozen frames
          4. Passive CNN Anti-Spoofing (MiniFASNetV2 + MiniFASNetV1SE) -> LIVE | SPOOF | UNCERTAIN
          5. Strictly on LIVE: Batched FaceNet 512-dim embedding + intra-burst continuity
        """
        checks: Dict[str, Dict[str, Any]] = {}
        num_frames = len(frames_bgr)

        if num_frames < 5:
            return {
                "antispoof_status": "FACE_QUALITY_FAILED",
                "verification_status": "FACE_QUALITY_FAILED",
                "liveness_passed": False,
                "liveness_score": 0.0,
                "checks": {"frame_count": {"passed": False, "value": num_frames, "code": "TOO_FEW_FRAMES"}},
                "neutral_embedding": None,
                "continuity_ok": False,
                "timings_ms": {},
            }

        t_start = time.perf_counter()

        # Check 1: MediaPipe BlazeFace detection + single-face + quality per frame
        usable_frames: List[np.ndarray] = []
        usable_boxes = []
        usable_crops: List[np.ndarray] = []
        usable_hashes: List[int] = []
        usable_blur_scores: List[float] = []
        multiple_faces_detected = False
        quality_issues: List[str] = []
        blur_limit = float(os.environ.get("BLUR_THRESHOLD", str(min(ENROLLMENT_BLUR_THRESHOLD, 35.0))))

        for frame in frames_bgr:
            img_h, img_w = frame.shape[:2]
            dets = self.detector.detect_faces(frame) if self.detector else []

            if len(dets) == 0:
                continue
            if len(dets) > 1:
                multiple_faces_detected = True
                continue

            box = dets[0]["box"]
            fx, fy, fw, fh = box
            face_ratio = float((fw * fh) / max(1, img_w * img_h))

            if fw < MIN_FACE_SIZE_PX or fh < MIN_FACE_SIZE_PX or face_ratio < PAS_MIN_FACE_RATIO:
                quality_issues.append("TOO_SMALL")
                continue

            crop_res = (
                self.detector.crop_face_with_margin(frame, box, margin=CROP_MARGIN, target_size=TARGET_CROP_SIZE)
                if self.detector
                else None
            )
            if crop_res is None:
                quality_issues.append("FACE_CUT_OFF")
                continue
            crop_bgr = crop_res[0]

            gray_face = cv2.cvtColor(crop_bgr, cv2.COLOR_BGR2GRAY)
            mean_bright = float(np.mean(gray_face))
            lap_var = float(cv2.Laplacian(gray_face, cv2.CV_64F).var())

            if mean_bright < 30.0 or mean_bright < (ENROLLMENT_MIN_BRIGHTNESS - 10.0):
                quality_issues.append("TOO_DARK")
                continue
            if mean_bright > (ENROLLMENT_MAX_BRIGHTNESS + 15.0):
                quality_issues.append("TOO_BRIGHT")
                continue
            if lap_var < blur_limit:
                quality_issues.append("TOO_BLURRY")
                continue

            usable_frames.append(frame)
            usable_boxes.append(box)
            usable_crops.append(crop_bgr)
            usable_hashes.append(calculate_dhash(crop_bgr))
            usable_blur_scores.append(lap_var)

        t_det = time.perf_counter()
        face_det_ms = round((t_det - t_start) * 1000, 1)

        if multiple_faces_detected:
            checks["face_presence"] = {"passed": False, "value": len(usable_frames), "code": "MULTIPLE_FACES"}
            return {
                "antispoof_status": "FACE_QUALITY_FAILED",
                "verification_status": "FACE_QUALITY_FAILED",
                "liveness_passed": False,
                "liveness_score": 0.0,
                "checks": checks,
                "neutral_embedding": None,
                "continuity_ok": False,
                "timings_ms": {"face_detection_ms": face_det_ms},
            }

        if len(usable_frames) == 0 and not quality_issues:
            checks["face_presence"] = {"passed": False, "value": 0.0, "code": "NO_FACE"}
            return {
                "antispoof_status": "FACE_NOT_DETECTED",
                "verification_status": "FACE_NOT_DETECTED",
                "liveness_passed": False,
                "liveness_score": 0.0,
                "checks": checks,
                "neutral_embedding": None,
                "continuity_ok": False,
                "timings_ms": {"face_detection_ms": face_det_ms},
            }

        min_usable_required = max(3, int(np.ceil(num_frames * 0.50)))
        if len(usable_frames) < min_usable_required:
            fail_code = quality_issues[0] if quality_issues else "FACE_QUALITY_FAILED"
            checks["face_quality"] = {
                "passed": False,
                "value": {"usable": len(usable_frames), "total": num_frames},
                "code": fail_code,
            }
            return {
                "antispoof_status": "FACE_QUALITY_FAILED",
                "verification_status": "FACE_QUALITY_FAILED",
                "liveness_passed": False,
                "liveness_score": 0.0,
                "checks": checks,
                "neutral_embedding": None,
                "continuity_ok": False,
                "timings_ms": {"face_detection_ms": face_det_ms},
            }

        checks["face_quality"] = {
            "passed": True,
            "value": round(len(usable_frames) / float(num_frames), 2),
            "code": "OK",
        }

        # Check 2: Temporal frozen/static duplicate frame check
        dup_count = 0
        if len(usable_hashes) > 1:
            for i in range(len(usable_hashes) - 1):
                if hamming_distance(usable_hashes[i], usable_hashes[i + 1]) == 0:
                    dup_count += 1
        dup_ratio = dup_count / float(max(1, len(usable_hashes) - 1))

        # Check 3: Passive optical screen-replay heuristics + Passive CNN Anti-Spoofing
        sample_step = max(1, len(usable_frames) // 5)
        sampled_indices = list(range(0, len(usable_frames), sample_step))[:5]
        sampled_frames = [usable_frames[i] for i in sampled_indices]
        sampled_boxes = [usable_boxes[i] for i in sampled_indices]
        sampled_crops = [usable_crops[i] for i in sampled_indices]

        optical_spoof = compute_combined_spoof_score(sampled_crops[:3])

        if self.antispoof_engine is not None:
            cnn_res = self.antispoof_engine.predict_frames(
                frames_bgr=sampled_frames,
                bboxes_xywh=sampled_boxes,
                optical_spoof_score=optical_spoof,
                dup_ratio=dup_ratio,
            )
        else:
            cnn_res = {
                "status": "UNCERTAIN",
                "code": "ANTISPOOF_ENGINE_NOT_LOADED",
                "confidence": 0.0,
                "live_probability": 0.0,
                "spoof_probability": 0.0,
                "optical_spoof_score": optical_spoof,
                "model_names": [],
            }

        t_spoof = time.perf_counter()
        liveness_ms = round((t_spoof - t_det) * 1000, 1)

        pas_status = cnn_res["status"]  # LIVE | SPOOF | UNCERTAIN
        pas_conf = float(cnn_res.get("confidence", 0.0))

        checks["passive_cnn"] = {
            "passed": pas_status == "LIVE",
            "value": {
                "live_probability": cnn_res.get("live_probability", 0.0),
                "optical_spoof": optical_spoof,
                "dup_ratio": round(dup_ratio, 2),
                "models": cnn_res.get("model_names", []),
            },
            "code": pas_status if pas_status != "LIVE" else "LIVE",
        }

        if pas_status != "LIVE":
            return {
                "antispoof_status": pas_status,
                "verification_status": pas_status,
                "liveness_passed": False,
                "liveness_score": round(cnn_res.get("live_probability", 0.0), 4),
                "checks": checks,
                "antispoof_details": cnn_res,
                "neutral_embedding": None,
                "continuity_ok": False,
                "timings_ms": {
                    "face_detection_ms": face_det_ms,
                    "liveness_ms": liveness_ms,
                },
            }

        # Check 4: Strictly after LIVE prediction -> Batched FaceNet 512-dim embedding + continuity
        order_by_sharpness = sorted(
            range(len(usable_crops)),
            key=lambda i: usable_blur_scores[i],
            reverse=True,
        )
        emb_indices = order_by_sharpness[: min(3, len(usable_crops))]
        emb_crops = [usable_crops[i] for i in emb_indices]

        embeddings = []
        if emb_crops and self.facenet_extractor:
            batch_feats = self.facenet_extractor.extract_batch(emb_crops, batch_size=len(emb_crops))
            for raw_feat in batch_feats:
                norm = np.linalg.norm(raw_feat)
                norm_feat = raw_feat / norm if norm > 1e-7 else raw_feat
                embeddings.append(norm_feat)

        t_emb = time.perf_counter()
        embedding_ms = round((t_emb - t_spoof) * 1000, 1)

        continuity_passed = True
        min_cosine = 1.0
        if len(embeddings) >= 2:
            for i in range(len(embeddings)):
                for j in range(i + 1, len(embeddings)):
                    cos_sim = float(np.dot(embeddings[i], embeddings[j]))
                    if cos_sim < min_cosine:
                        min_cosine = cos_sim
                    if cos_sim < CONTINUITY_MIN:
                        continuity_passed = False
        elif self.facenet_extractor is not None and not embeddings:
            continuity_passed = False
            min_cosine = 0.0

        checks["identity_continuity"] = {
            "passed": continuity_passed,
            "value": round(min_cosine, 3),
            "code": "OK" if continuity_passed else "IDENTITY_CHANGED",
        }

        timings_ms = {
            "face_detection_ms": face_det_ms,
            "liveness_ms": liveness_ms,
            "embedding_ms": embedding_ms,
        }

        if not continuity_passed:
            return {
                "antispoof_status": "UNCERTAIN",
                "verification_status": "UNCERTAIN",
                "liveness_passed": False,
                "liveness_score": round(pas_conf, 4),
                "checks": checks,
                "antispoof_details": cnn_res,
                "neutral_embedding": None,
                "continuity_ok": False,
                "timings_ms": timings_ms,
            }

        # Aggregate normalized unit embedding across live frames for stronger identity matching
        mean_emb = np.mean(np.vstack(embeddings), axis=0) if len(embeddings) > 1 else embeddings[0]
        mean_norm = np.linalg.norm(mean_emb)
        if mean_norm > 1e-7:
            mean_emb = mean_emb / mean_norm
        neutral_emb_list = [round(float(v), 6) for v in mean_emb.tolist()] if embeddings else None

        return {
            "antispoof_status": "LIVE",
            "verification_status": "LIVE",
            "liveness_passed": True,
            "liveness_score": round(pas_conf, 4),
            "checks": checks,
            "antispoof_details": cnn_res,
            "neutral_embedding": neutral_emb_list,
            "continuity_ok": True,
            "timings_ms": timings_ms,
        }


# Preserve backward-compatible alias if any external script imports LivenessAnalyzer
LivenessAnalyzer = PassiveLivenessAnalyzer

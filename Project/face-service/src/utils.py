"""
Utility classes and helper functions for face detection, CNN feature extraction,
temporal prediction smoothing, and safe image I/O.
"""

from collections import deque
import importlib.util
import json
import logging
from pathlib import Path
import sys
import types
import urllib.request
from typing import Dict, List, Optional, Tuple

import cv2
import numpy as np
import torch

import mediapipe as mp
from mediapipe.tasks import python
from mediapipe.tasks.python import vision

from src.config import (
    BLAZEFACE_MODEL_PATH,
    BLAZEFACE_MODEL_URL,
    BOX_COLOR_BGR,
    BOX_THICKNESS,
    CNN_INPUT_SIZE,
    CROP_MARGIN,
    DEFAULT_CONFIDENCE_THRESHOLD,
    DEFAULT_SIMILARITY_THRESHOLD,
    DETECTION_CONFIDENCE_THRESHOLD,
    FEATURE_DIMENSION,
    IMAGENET_MEAN,
    IMAGENET_STD,
    SMOOTHING_WINDOW_SIZE,
    TARGET_CROP_SIZE,
    TEXT_BG_COLOR_BGR,
    TEXT_COLOR_BGR,
)

logger = logging.getLogger(__name__)


def ensure_blazeface_model(model_path: Optional[Path] = None) -> Path:
    """
    Ensure the MediaPipe BlazeFace short-range tflite model exists locally.
    Downloads it from Google's official repository if missing.
    """
    target_path = Path(model_path) if model_path else BLAZEFACE_MODEL_PATH
    target_path.parent.mkdir(parents=True, exist_ok=True)

    if not target_path.exists() or target_path.stat().st_size == 0:
        logger.info("Downloading BlazeFace model to %s...", target_path)
        urllib.request.urlretrieve(BLAZEFACE_MODEL_URL, str(target_path))
        logger.info("BlazeFace model downloaded successfully.")

    return target_path


def load_image_bgr(image_path: Path | str) -> Optional[np.ndarray]:
    """
    Safely load an image from disk using OpenCV with support for Windows paths
    containing spaces and unicode characters.
    """
    path_obj = Path(image_path)
    if not path_obj.exists() or not path_obj.is_file():
        logger.error("Image file does not exist: %s", path_obj)
        return None

    try:
        data = np.fromfile(str(path_obj), dtype=np.uint8)
        image = cv2.imdecode(data, cv2.IMREAD_COLOR)
        if image is None or image.size == 0:
            logger.error("Failed to decode image: %s", path_obj)
            return None
        return image
    except Exception as exc:
        logger.error("Exception while reading image %s: %s", path_obj, exc)
        return None


def save_image_bgr(image_path: Path | str, image_bgr: np.ndarray) -> bool:
    """
    Safely save an image to disk supporting Windows paths and unicode characters.
    """
    path_obj = Path(image_path)
    path_obj.parent.mkdir(parents=True, exist_ok=True)
    ext = path_obj.suffix.lower() if path_obj.suffix else ".jpg"

    try:
        success, encoded_img = cv2.imencode(ext, image_bgr)
        if not success:
            logger.error("Failed to encode image to %s", ext)
            return False
        encoded_img.tofile(str(path_obj))
        return True
    except Exception as exc:
        logger.error("Exception while saving image %s: %s", path_obj, exc)
        return False


class MediaPipeFaceDetector:
    """
    Wrapper around MediaPipe Vision FaceDetector for detecting and cropping faces.
    """

    def __init__(
        self,
        min_detection_confidence: float = DETECTION_CONFIDENCE_THRESHOLD,
        model_path: Optional[Path] = None,
    ):
        self.model_path = ensure_blazeface_model(model_path)
        self.min_confidence = min_detection_confidence

        base_options = python.BaseOptions(model_asset_path=str(self.model_path))
        options = vision.FaceDetectorOptions(
            base_options=base_options,
            min_detection_confidence=self.min_confidence,
        )
        self.detector = vision.FaceDetector.create_from_options(options)

    def detect_faces(self, image_bgr: np.ndarray) -> List[Dict]:
        """
        Detect faces in a BGR OpenCV image.
        Returns a list of dicts with keys:
          - 'box': (x, y, w, h) in absolute pixel coordinates
          - 'score': float confidence score
        """
        if image_bgr is None or image_bgr.size == 0:
            return []

        # Convert OpenCV BGR to RGB for MediaPipe Image
        image_rgb = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2RGB)
        mp_image = mp.Image(image_format=mp.ImageFormat.SRGB, data=image_rgb)
        detection_result = self.detector.detect(mp_image)

        detections = []
        img_h, img_w = image_bgr.shape[:2]

        for det in detection_result.detections:
            score = float(det.categories[0].score) if det.categories else 1.0
            bbox = det.bounding_box
            # MediaPipe bounding box pixel coordinates
            x = int(bbox.origin_x)
            y = int(bbox.origin_y)
            w = int(bbox.width)
            h = int(bbox.height)

            # Clamp bounding box inside image boundaries
            x = max(0, min(x, img_w - 1))
            y = max(0, min(y, img_h - 1))
            w = max(1, min(w, img_w - x))
            h = max(1, min(h, img_h - y))

            detections.append({
                "box": (x, y, w, h),
                "score": score,
            })

        return detections

    def crop_face_with_margin(
        self,
        image_bgr: np.ndarray,
        box: Tuple[int, int, int, int],
        margin: float = CROP_MARGIN,
        target_size: Tuple[int, int] = TARGET_CROP_SIZE,
    ) -> Optional[Tuple[np.ndarray, Tuple[int, int, int, int]]]:
        """
        Crop face region with a configurable percentage margin and resize to target_size.
        Returns:
            (cropped_face_bgr, (clamped_x, clamped_y, clamped_w, clamped_h)) or None.
        """
        if image_bgr is None or image_bgr.size == 0:
            return None

        img_h, img_w = image_bgr.shape[:2]
        x, y, w, h = box

        if w <= 0 or h <= 0:
            return None

        # Calculate expanded box around face center
        center_x = x + w / 2.0
        center_y = y + h / 2.0

        new_w = w * (1.0 + margin)
        new_h = h * (1.0 + margin)

        x1 = int(round(center_x - new_w / 2.0))
        y1 = int(round(center_y - new_h / 2.0))
        x2 = int(round(center_x + new_w / 2.0))
        y2 = int(round(center_y + new_h / 2.0))

        # Clamp coordinates to image bounds
        x1_clamped = max(0, min(x1, img_w - 1))
        y1_clamped = max(0, min(y1, img_h - 1))
        x2_clamped = max(1, min(x2, img_w))
        y2_clamped = max(1, min(y2, img_h))

        if x2_clamped <= x1_clamped or y2_clamped <= y1_clamped:
            return None

        cropped = image_bgr[y1_clamped:y2_clamped, x1_clamped:x2_clamped]
        if cropped.size == 0:
            return None

        # High-quality resize: INTER_AREA for downsampling, INTER_LINEAR for upsampling
        interp = (
            cv2.INTER_AREA
            if (cropped.shape[1] > target_size[0] or cropped.shape[0] > target_size[1])
            else cv2.INTER_LINEAR
        )
        resized = cv2.resize(cropped, target_size, interpolation=interp)

        expanded_box = (
            x1_clamped,
            y1_clamped,
            x2_clamped - x1_clamped,
            y2_clamped - y1_clamped,
        )
        return resized, expanded_box

    def close(self):
        """Clean up MediaPipe resources."""
        if hasattr(self, "detector") and self.detector is not None:
            self.detector.close()


class MobileNetV3FeatureExtractor:
    """
    CNN feature extractor using pretrained MobileNetV3-Small from torchvision.
    Bypasses the final 1000-class classification head to return 1024-dim embeddings.
    """

    def __init__(self, device: Optional[str] = None):
        if device is None:
            self.device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
        else:
            self.device = torch.device(device)

        logger.info("Initializing MobileNetV3-Small on %s...", self.device)
        import torchvision.transforms as transforms
        from torchvision.models import MobileNet_V3_Small_Weights, mobilenet_v3_small

        weights = MobileNet_V3_Small_Weights.DEFAULT
        self.model = mobilenet_v3_small(weights=weights)

        # Replace final classification projection (classifier[3]) with Identity
        # MobileNetV3 classifier structure:
        # [0]: Linear(576, 1024)
        # [1]: Hardswish()
        # [2]: Dropout(0.2)
        # [3]: Linear(1024, 1000) -> Replaced with nn.Identity() to extract 1024-dim features
        self.model.classifier[3] = torch.nn.Identity()

        self.model.eval()
        self.model.to(self.device)

        # Preprocessing transforms compatible with torchvision pretrained weights
        self.transform = transforms.Compose([
            transforms.ToPILImage(),
            transforms.Resize(CNN_INPUT_SIZE, interpolation=transforms.InterpolationMode.BILINEAR),
            transforms.ToTensor(),
            transforms.Normalize(mean=IMAGENET_MEAN, std=IMAGENET_STD),
        ])

    def extract_features(self, image_bgr: np.ndarray) -> np.ndarray:
        """
        Extract a 1024-dimensional feature vector from a single cropped BGR face image.
        Returns:
            np.ndarray of shape (1024,), dtype float32.
        """
        if image_bgr is None or image_bgr.size == 0:
            raise ValueError("Input image is empty or invalid.")

        image_rgb = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2RGB)
        tensor = self.transform(image_rgb).unsqueeze(0).to(self.device)

        with torch.no_grad():
            feat = self.model(tensor)
            feat = torch.flatten(feat, 1)

        feature_vector = feat.squeeze(0).cpu().numpy().astype(np.float32)
        return feature_vector

    def extract_batch(self, images_bgr: List[np.ndarray], batch_size: int = 32) -> np.ndarray:
        """
        Extract features from a batch of images.
        Returns:
            np.ndarray of shape (N, 1024), dtype float32.
        """
        if not images_bgr:
            return np.empty((0, FEATURE_DIMENSION), dtype=np.float32)

        all_features = []
        for i in range(0, len(images_bgr), batch_size):
            batch = images_bgr[i : i + batch_size]
            tensors = [
                self.transform(cv2.cvtColor(img, cv2.COLOR_BGR2RGB))
                for img in batch
            ]
            batch_tensor = torch.stack(tensors).to(self.device)
            with torch.no_grad():
                feats = self.model(batch_tensor)
                feats = torch.flatten(feats, 1)
            all_features.append(feats.cpu().numpy().astype(np.float32))

        return np.vstack(all_features)


def _load_facenet_components():
    """
    Load InceptionResnetV1 and fixed_image_standardization from facenet-pytorch.
    Falls back to loading inception_resnet_v1 directly when facenet_pytorch's
    eager MTCNN/torchvision import fails (e.g. blocked torchvision C++ ops).
    """
    try:
        from facenet_pytorch import InceptionResnetV1, fixed_image_standardization
        return InceptionResnetV1, fixed_image_standardization
    except (RuntimeError, OSError) as exc:
        logger.warning(
            "Standard facenet_pytorch import failed (%s); loading InceptionResnetV1 directly without torchvision.",
            exc,
        )

    spec = importlib.util.find_spec("facenet_pytorch")
    if spec is None or not spec.submodule_search_locations:
        raise ImportError(
            "facenet-pytorch is required for FaceNetFeatureExtractor. "
            "Install it with: pip install facenet-pytorch --no-deps requests tqdm"
        )

    pkg_dir = Path(next(iter(spec.submodule_search_locations)))
    models_dir = pkg_dir / "models"
    utils_dir = models_dir / "utils"

    for pkg_name, pkg_path in (
        ("facenet_pytorch", pkg_dir),
        ("facenet_pytorch.models", models_dir),
        ("facenet_pytorch.models.utils", utils_dir),
    ):
        stub = types.ModuleType(pkg_name)
        stub.__path__ = [str(pkg_path)]
        stub.__package__ = pkg_name
        sys.modules[pkg_name] = stub

    def _load_submodule(full_name: str, file_path: Path):
        sub_spec = importlib.util.spec_from_file_location(full_name, str(file_path))
        if sub_spec is None or sub_spec.loader is None:
            raise ImportError(f"Could not load submodule {full_name} from {file_path}")
        module = importlib.util.module_from_spec(sub_spec)
        sys.modules[full_name] = module
        sub_spec.loader.exec_module(module)
        return module

    _load_submodule("facenet_pytorch.models.utils.download", utils_dir / "download.py")
    resnet_mod = _load_submodule(
        "facenet_pytorch.models.inception_resnet_v1",
        models_dir / "inception_resnet_v1.py",
    )

    def _fixed_image_standardization(image_tensor: torch.Tensor) -> torch.Tensor:
        return (image_tensor - 127.5) / 128.0

    # Populate stub package attributes so subsequent imports from facenet_pytorch succeed in-process
    facenet_pkg = sys.modules["facenet_pytorch"]
    facenet_pkg.InceptionResnetV1 = resnet_mod.InceptionResnetV1
    facenet_pkg.fixed_image_standardization = _fixed_image_standardization

    return resnet_mod.InceptionResnetV1, _fixed_image_standardization


class FaceNetFeatureExtractor:
    """
    Feature extractor using pretrained FaceNet (InceptionResnetV1) from facenet-pytorch.
    Extracts L2-normalized face embeddings with dynamically determined dimension (e.g. 512).
    """

    def __init__(
        self,
        pretrained: str = "vggface2",
        device: Optional[str] = None,
    ):
        if device is None or str(device).lower() == "auto":
            self.device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
        else:
            self.device = torch.device(device)

        logger.info("Initializing FaceNet (InceptionResnetV1 pretrained='%s') on %s...", pretrained, self.device)
        try:
            InceptionResnetV1, fixed_image_standardization = _load_facenet_components()
            self._standardize = fixed_image_standardization
            try:
                self.model = InceptionResnetV1(pretrained=pretrained).eval().to(self.device)
            except RuntimeError as cuda_err:
                if self.device.type == "cuda":
                    logger.warning("CUDA initialization failed (%s); falling back to CPU.", cuda_err)
                    self.device = torch.device("cpu")
                    self.model = InceptionResnetV1(pretrained=pretrained).eval().to(self.device)
                else:
                    raise
        except ImportError as exc:
            raise ImportError(
                "facenet-pytorch is required for FaceNetFeatureExtractor. "
                "Install it with: pip install facenet-pytorch --no-deps requests tqdm"
            ) from exc

        # Determine embedding dimension dynamically from model
        with torch.inference_mode():
            dummy = torch.zeros(1, 3, 160, 160, device=self.device)
            dummy_out = self.model(dummy)
            self.embedding_dimension = int(dummy_out.shape[-1])

        logger.info("FaceNet initialized. Embedding dimension: %d", self.embedding_dimension)

    def preprocess_image(self, image_bgr: np.ndarray, target_size: Tuple[int, int] = (160, 160)) -> torch.Tensor:
        """
        Preprocesses a BGR cropped face image according to FaceNet requirements:
        1. Convert BGR to RGB.
        2. Resize to 160x160 with high-quality interpolation.
        3. Convert uint8 image [0, 255] to float32 tensor and apply fixed standardization ((x - 127.5) / 128.0).
        """
        if image_bgr is None or image_bgr.size == 0:
            raise ValueError("Input image is empty or invalid.")

        image_rgb = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2RGB)
        if (image_rgb.shape[1], image_rgb.shape[0]) != target_size:
            interp = (
                cv2.INTER_AREA
                if (image_rgb.shape[1] > target_size[0] or image_rgb.shape[0] > target_size[1])
                else cv2.INTER_LINEAR
            )
            image_rgb = cv2.resize(image_rgb, target_size, interpolation=interp)

        tensor = torch.from_numpy(image_rgb).permute(2, 0, 1).float()
        tensor = self._standardize(tensor)
        return tensor

    def extract_features(self, image_bgr: np.ndarray) -> np.ndarray:
        """
        Extract feature embedding from a single cropped BGR face image.
        Returns 1D np.ndarray of shape (embedding_dim,), dtype float32.
        """
        tensor = self.preprocess_image(image_bgr).unsqueeze(0).to(self.device)
        with torch.inference_mode():
            feat = self.model(tensor)
            feat = torch.flatten(feat, 1)
        return feat.squeeze(0).cpu().numpy().astype(np.float32)

    def extract_batch(self, images_bgr: List[np.ndarray], batch_size: int = 32) -> np.ndarray:
        """
        Extract features from a batch of images.
        Returns np.ndarray of shape (N, embedding_dim), dtype float32.
        """
        if not images_bgr:
            return np.empty((0, self.embedding_dimension), dtype=np.float32)

        all_features = []
        for i in range(0, len(images_bgr), batch_size):
            batch = images_bgr[i : i + batch_size]
            tensors = [self.preprocess_image(img) for img in batch]
            batch_tensor = torch.stack(tensors).to(self.device)
            with torch.inference_mode():
                feats = self.model(batch_tensor)
                feats = torch.flatten(feats, 1)
            all_features.append(feats.cpu().numpy().astype(np.float32))

        return np.vstack(all_features)


class TemporalPredictionSmoother:
    """
    Smooths webcam identity predictions over recent frames using moving-average
    probability estimates to eliminate visual flicker.
    """

    def __init__(
        self,
        window_size: int = SMOOTHING_WINDOW_SIZE,
        confidence_threshold: float = DEFAULT_CONFIDENCE_THRESHOLD,
        similarity_threshold: float = DEFAULT_SIMILARITY_THRESHOLD,
    ):
        self.window_size = window_size
        self.confidence_threshold = confidence_threshold
        self.similarity_threshold = similarity_threshold
        # Tracks map from track_id -> deque of probability vectors
        self.history: Dict[int, deque] = {}
        self.track_boxes: Dict[int, Tuple[int, int, int, int]] = {}
        self.track_labels: Dict[int, int] = {}
        self.next_track_id = 0

    def _compute_iou(self, boxA: Tuple[int, int, int, int], boxB: Tuple[int, int, int, int]) -> float:
        xA = max(boxA[0], boxB[0])
        yA = max(boxA[1], boxB[1])
        xB = min(boxA[0] + boxA[2], boxB[0] + boxB[2])
        yB = min(boxA[1] + boxA[3], boxB[1] + boxB[3])

        inter_area = max(0, xB - xA) * max(0, yB - yA)
        areaA = boxA[2] * boxA[3]
        areaB = boxB[2] * boxB[3]
        union_area = float(areaA + areaB - inter_area)

        return inter_area / union_area if union_area > 0 else 0.0

    def update(
        self,
        box: Tuple[int, int, int, int],
        probs: np.ndarray,
        classes: List[str],
        cosine_sim: float = 1.0,
    ) -> Tuple[str, float]:
        """
        Process prediction for a detected face.
        Uses cosine similarity for open-set unknown rejection.
        When smoothing is enabled, ensures genuine identity changes switch immediately.
        """
        curr_idx = int(np.argmax(probs))
        curr_prob = float(probs[curr_idx])

        # 1. Open-Set Rejection: If the face is far from all enrolled identities in feature space
        if cosine_sim < self.similarity_threshold:
            return "Unknown", float(cosine_sim)

        # 2. Instantaneous prediction if smoothing window is 1 or disabled
        if self.window_size <= 1:
            if curr_prob >= self.confidence_threshold:
                return classes[curr_idx], curr_prob
            return "Unknown", curr_prob

        # 3. Associate detection with existing spatial track
        best_track_id = None
        best_iou = 0.30

        for track_id, last_box in list(self.track_boxes.items()):
            iou = self._compute_iou(box, last_box)
            if iou > best_iou:
                best_iou = iou
                best_track_id = track_id

        if best_track_id is None:
            best_track_id = self.next_track_id
            self.next_track_id += 1
            self.history[best_track_id] = deque(maxlen=self.window_size)
            self.track_labels[best_track_id] = curr_idx

        # If the detected face identity changes decisively, clear past history
        # so the model never gets stuck on a previous person's name
        prev_label = self.track_labels.get(best_track_id)
        if prev_label is not None and prev_label != curr_idx and curr_prob > 0.50:
            self.history[best_track_id].clear()
            self.track_labels[best_track_id] = curr_idx

        self.track_boxes[best_track_id] = box
        self.history[best_track_id].append(probs)

        # Compute rolling average probability vector
        avg_probs = np.mean(self.history[best_track_id], axis=0)
        max_idx = int(np.argmax(avg_probs))
        max_prob = float(avg_probs[max_idx])
        self.track_labels[best_track_id] = max_idx

        if max_prob >= self.confidence_threshold:
            name = classes[max_idx]
        else:
            name = "Unknown"

        return name, max_prob

    def cleanup_absent_tracks(self, current_boxes: List[Tuple[int, int, int, int]]):
        """Remove tracks that were not updated in the current frame."""
        active_track_ids = set()
        for box in current_boxes:
            for track_id, last_box in self.track_boxes.items():
                if self._compute_iou(box, last_box) > 0.30:
                    active_track_ids.add(track_id)

        to_remove = [tid for tid in list(self.track_boxes.keys()) if tid not in active_track_ids]
        for tid in to_remove:
            self.track_boxes.pop(tid, None)
            self.history.pop(tid, None)
            self.track_labels.pop(tid, None)


def draw_face_annotation(
    frame_bgr: np.ndarray,
    box: Tuple[int, int, int, int],
    name: str,
    confidence: float,
    box_color: Tuple[int, int, int] = BOX_COLOR_BGR,
    text_color: Tuple[int, int, int] = TEXT_COLOR_BGR,
    bg_color: Tuple[int, int, int] = TEXT_BG_COLOR_BGR,
) -> np.ndarray:
    """
    Draw a rectangular bounding box and readable name label banner on the frame.
    Supports clear visual distinction between verified staff and unverified/unknown faces.
    """
    x, y, w, h = box
    frame_h, frame_w = frame_bgr.shape[:2]

    # Format label text and determine styling
    is_unverified = (
        name in ("Unknown", "Face detected — identity not verified", "Face detected - identity not verified")
        or name.startswith("Unknown")
    )
    if is_unverified:
        label = "Face detected — identity not verified"
        if box_color == BOX_COLOR_BGR:
            box_color = (0, 100, 220)  # Amber/red alerting box
            bg_color = (0, 100, 220)
    else:
        label = f"{name} ({confidence * 100:.0f}%)"

    font = cv2.FONT_HERSHEY_SIMPLEX
    font_scale = 0.58
    font_thickness = 2
    (text_w, text_h), baseline = cv2.getTextSize(label, font, font_scale, font_thickness)

    # Draw bounding box around face
    cv2.rectangle(frame_bgr, (x, y), (x + w, y + h), box_color, BOX_THICKNESS)

    # Draw label banner directly below or above the bounding box
    banner_y1 = y + h
    banner_y2 = banner_y1 + text_h + 10

    if banner_y2 > frame_h:
        banner_y2 = y
        banner_y1 = max(0, y - text_h - 10)
        text_y = banner_y2 - 6
    else:
        text_y = banner_y1 + text_h + 4

    # Prevent banner from clipping off left or right screen boundaries
    banner_x1 = max(0, min(x, frame_w - text_w - 12))
    banner_x2 = min(frame_w, banner_x1 + text_w + 12)
    text_x = banner_x1 + 6

    cv2.rectangle(frame_bgr, (banner_x1, banner_y1), (banner_x2, banner_y2), bg_color, -1)
    cv2.putText(
        frame_bgr,
        label,
        (text_x, text_y),
        font,
        font_scale,
        text_color,
        font_thickness,
        cv2.LINE_AA,
    )
    return frame_bgr


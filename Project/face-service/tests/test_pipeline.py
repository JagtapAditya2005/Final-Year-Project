"""
Unit and integration tests for Face-Name Attendance Prediction System (FaceNet Pipeline).
Tests dataset validation, image preprocessing, face cropping, FaceNet feature extraction,
SVM training, label mapping, model serialization, unknown-person rejection,
and error handling.
"""

from pathlib import Path
import tempfile
import cv2
import joblib
import numpy as np
import pytest
from sklearn.preprocessing import Normalizer
from sklearn.svm import SVC

from src.config import (
    BOX_COLOR_BGR,
    FACENET_INPUT_SIZE,
    TARGET_CROP_SIZE,
)
from src.utils import (
    FaceNetFeatureExtractor,
    MediaPipeFaceDetector,
    TemporalPredictionSmoother,
    draw_face_annotation,
    load_image_bgr,
    save_image_bgr,
)
from src.validate_dataset import validate_dataset
from src.predict_webcam import verify_model_artifacts


class TestImageLoadingAndCorruptedHandling:
    """Test image loading, saving, and corrupted file handling."""

    def test_load_nonexistent_image(self):
        result = load_image_bgr("non_existent_image_12345.jpg")
        assert result is None

    def test_load_and_save_valid_image(self, tmp_path):
        dummy_img = np.zeros((100, 100, 3), dtype=np.uint8)
        dummy_img[20:50, 20:50] = (255, 128, 0)

        test_file = tmp_path / "test_valid.jpg"
        save_success = save_image_bgr(test_file, dummy_img)
        assert save_success is True
        assert test_file.exists()

        loaded = load_image_bgr(test_file)
        assert loaded is not None
        assert loaded.shape == (100, 100, 3)

    def test_corrupted_image_handling(self, tmp_path):
        corrupted_file = tmp_path / "corrupted.jpg"
        with open(corrupted_file, "wb") as f:
            f.write(b"NOT_A_REAL_IMAGE_DATA_HEADER_CORRUPTED")

        loaded = load_image_bgr(corrupted_file)
        assert loaded is None


@pytest.fixture(scope="module")
def shared_detector():
    det = MediaPipeFaceDetector()
    yield det
    det.close()


@pytest.fixture(scope="module")
def shared_facenet_extractor():
    return FaceNetFeatureExtractor(pretrained="vggface2", device="cpu")


class TestFaceCroppingAndBoundaries:
    """Test face cropping, margin expansion, and boundary clamping."""

    def test_crop_face_dimensions_and_target_size(self, shared_detector):
        image = np.zeros((300, 300, 3), dtype=np.uint8)
        box = (50, 50, 100, 100)  # x, y, w, h

        crop_res = shared_detector.crop_face_with_margin(
            image_bgr=image,
            box=box,
            margin=0.20,
            target_size=TARGET_CROP_SIZE,
        )

        assert crop_res is not None
        cropped_img, expanded_box = crop_res

        # Crop must match required 160x160 resolution
        assert cropped_img.shape == (TARGET_CROP_SIZE[1], TARGET_CROP_SIZE[0], 3)
        assert expanded_box[2] > 0 and expanded_box[3] > 0

    def test_crop_at_image_boundaries_clamping(self, shared_detector):
        # Box touching border: (0, 0, 80, 80) in 200x200 image
        image = np.zeros((200, 200, 3), dtype=np.uint8)
        box = (0, 0, 80, 80)

        crop_res = shared_detector.crop_face_with_margin(
            image_bgr=image,
            box=box,
            margin=0.30,
            target_size=TARGET_CROP_SIZE,
        )

        assert crop_res is not None
        cropped_img, (cx, cy, cw, ch) = crop_res

        assert cx >= 0
        assert cy >= 0
        assert cx + cw <= 200
        assert cy + ch <= 200
        assert cropped_img.shape == (160, 160, 3)

    def test_invalid_or_empty_bounding_box(self, shared_detector):
        image = np.zeros((100, 100, 3), dtype=np.uint8)
        crop_res = shared_detector.crop_face_with_margin(image, (10, 10, 0, 0))
        assert crop_res is None

        crop_res = shared_detector.crop_face_with_margin(image, (10, 10, -5, -5))
        assert crop_res is None


class TestFaceNetEmbeddingProperties:
    """Test pretrained FaceNet feature extraction."""

    def test_feature_vector_shape_and_type(self, shared_facenet_extractor):
        dummy_face = np.full((160, 160, 3), 128, dtype=np.uint8)
        feat = shared_facenet_extractor.extract_features(dummy_face)

        assert isinstance(feat, np.ndarray)
        assert feat.shape == (512,)
        assert feat.dtype == np.float32

    def test_deterministic_feature_extraction(self, shared_facenet_extractor):
        rng = np.random.default_rng(123)
        dummy_face = rng.integers(0, 256, (160, 160, 3), dtype=np.uint8)

        feat1 = shared_facenet_extractor.extract_features(dummy_face)
        feat2 = shared_facenet_extractor.extract_features(dummy_face)

        np.testing.assert_allclose(feat1, feat2, rtol=1e-5, atol=1e-5)


class TestUnknownPersonHandlingAndSmoothing:
    """Test confidence thresholding, unknown-person rejection, and temporal smoother."""

    def test_unknown_rejection_low_confidence(self):
        smoother = TemporalPredictionSmoother(window_size=3, confidence_threshold=0.70)
        classes = ["Alice", "Bob"]
        box = (10, 10, 50, 50)

        # Uncertain prediction: [0.52, 0.48] (below 0.70 threshold)
        uncertain_probs = np.array([0.52, 0.48], dtype=np.float32)
        name, conf = smoother.update(box, uncertain_probs, classes)

        assert name == "Unknown"
        assert conf < 0.70

    def test_known_acceptance_high_confidence(self):
        smoother = TemporalPredictionSmoother(window_size=3, confidence_threshold=0.70)
        classes = ["Alice", "Bob"]
        box = (10, 10, 50, 50)

        # Confident prediction: [0.95, 0.05]
        confident_probs = np.array([0.95, 0.05], dtype=np.float32)
        name, conf = smoother.update(box, confident_probs, classes)

        assert name == "Alice"
        assert conf >= 0.70

    def test_draw_face_annotation_output_format(self):
        frame = np.zeros((480, 640, 3), dtype=np.uint8)
        box = (100, 100, 120, 120)

        annotated = draw_face_annotation(
            frame_bgr=frame,
            box=box,
            name="Rahul",
            confidence=0.92,
            box_color=BOX_COLOR_BGR,
        )
        assert annotated is not None
        assert annotated.shape == (480, 640, 3)

    def test_draw_face_annotation_unverified(self):
        frame = np.zeros((480, 640, 3), dtype=np.uint8)
        box = (100, 100, 120, 120)

        annotated = draw_face_annotation(
            frame_bgr=frame,
            box=box,
            name="Unknown",
            confidence=-0.16,
        )
        assert annotated is not None

    def test_verify_model_artifacts(self):
        assert verify_model_artifacts() is True

    def test_unknown_rejection_low_similarity(self):
        smoother = TemporalPredictionSmoother(window_size=3, confidence_threshold=0.60, similarity_threshold=0.65)
        classes = ["Alice", "Bob"]
        box = (10, 10, 50, 50)
        probs = np.array([0.90, 0.10], dtype=np.float32)

        # High probability from closed-set softmax, but low cosine similarity (unfamiliar face)
        name, score = smoother.update(box, probs, classes, cosine_sim=0.45)
        assert name == "Unknown"
        assert score == 0.45

    def test_instant_identity_switch_no_stickiness(self):
        smoother = TemporalPredictionSmoother(window_size=5, confidence_threshold=0.60, similarity_threshold=0.65)
        classes = ["Alice", "Bob"]
        box = (10, 10, 50, 50)

        # 3 frames of Alice
        alice_probs = np.array([0.92, 0.08], dtype=np.float32)
        for _ in range(3):
            name, _ = smoother.update(box, alice_probs, classes, cosine_sim=0.85)
        assert name == "Alice"

        # Now Bob appears in the frame
        bob_probs = np.array([0.05, 0.95], dtype=np.float32)
        name, conf = smoother.update(box, bob_probs, classes, cosine_sim=0.88)
        assert name == "Bob"
        assert conf > 0.60


class TestFaceNetDirectFeatureExtraction:
    """Test FaceNet feature extraction from image directories."""

    def test_extract_all_facenet_features_direct(self, tmp_path):
        from src.extract_facenet_features import extract_all_facenet_features

        dataset_dir = tmp_path / "dataset" / "original"
        person_a = dataset_dir / "PersonA"
        person_b = dataset_dir / "PersonB"
        person_a.mkdir(parents=True)
        person_b.mkdir(parents=True)

        for i in range(2):
            img_a = np.full((160, 160, 3), 100 + i * 20, dtype=np.uint8)
            img_b = np.full((160, 160, 3), 20 + i * 20, dtype=np.uint8)
            cv2.imwrite(str(person_a / f"img_{i:03d}.jpg"), img_a)
            cv2.imwrite(str(person_b / f"img_{i:03d}.jpg"), img_b)

        out_npz = tmp_path / "models" / "facenet_features.npz"
        out_cfg = tmp_path / "models" / "facenet_config.json"

        feats, labels, classes, sources = extract_all_facenet_features(
            dataset_dir=dataset_dir,
            output_npz=out_npz,
            config_path=out_cfg,
            device="cpu",
        )

        assert feats.shape == (4, 512)
        assert len(labels) == 4
        assert classes == ["PersonA", "PersonB"]
        assert len(sources) == 4
        assert out_npz.exists()
        assert out_cfg.exists()

"""
Unit and integration tests for FaceNet + SVM face recognition pipeline and FastAPI endpoints.
"""

from pathlib import Path
import os
import cv2
import joblib
import numpy as np
import pytest
import torch
from sklearn.preprocessing import Normalizer
from sklearn.svm import SVC
from fastapi.testclient import TestClient

os.environ.setdefault("FACE_SERVICE_API_KEY", "test-internal-key-12345")

from src.config import (
    FACENET_INPUT_SIZE,
    TARGET_CROP_SIZE,
)
from src.utils import (
    FaceNetFeatureExtractor,
    MediaPipeFaceDetector,
    TemporalPredictionSmoother,
)
from src.api import app

AUTH_HEADERS = {"X-Internal-Api-Key": os.environ["FACE_SERVICE_API_KEY"]}


@pytest.fixture(scope="module")
def facenet_extractor():
    return FaceNetFeatureExtractor(pretrained="vggface2", device="cpu")


@pytest.fixture(scope="module")
def face_detector():
    det = MediaPipeFaceDetector()
    yield det
    det.close()


class TestFaceNetPreprocessingAndFeatureExtraction:
    """Tests for FaceNet input tensor preparation and embedding properties."""

    def test_dynamic_embedding_dimension(self, facenet_extractor):
        assert hasattr(facenet_extractor, "embedding_dimension")
        assert facenet_extractor.embedding_dimension == 512

    def test_preprocessing_tensor_output(self, facenet_extractor):
        dummy_img = np.zeros((200, 200, 3), dtype=np.uint8)
        dummy_img[:, :] = [128, 128, 128]
        tensor = facenet_extractor.preprocess_image(dummy_img, target_size=(160, 160))

        assert isinstance(tensor, torch.Tensor)
        assert tensor.shape == (3, 160, 160)
        # Expected standardization: (128 - 127.5) / 128.0 = 0.5 / 128.0 ~= 0.0039
        assert abs(tensor[0, 0, 0].item() - (0.5 / 128.0)) < 0.05

    def test_feature_embedding_shape_and_l2_norm(self, facenet_extractor):
        dummy_img = np.zeros((160, 160, 3), dtype=np.uint8)
        dummy_img[30:130, 30:130] = [200, 150, 100]
        feat = facenet_extractor.extract_features(dummy_img)

        assert isinstance(feat, np.ndarray)
        assert feat.shape == (512,)
        assert feat.dtype == np.float32
        # InceptionResnetV1 embeddings natively have unit L2 norm
        norm = np.linalg.norm(feat)
        assert abs(norm - 1.0) < 1e-3

    def test_batch_extraction(self, facenet_extractor):
        batch = [np.zeros((160, 160, 3), dtype=np.uint8) for _ in range(3)]
        feats = facenet_extractor.extract_batch(batch, batch_size=2)
        assert feats.shape == (3, 512)


class TestFaceNetSVMAndRejection:
    """Tests for SVM fitting, unit hypersphere centroids, and rejection logic."""

    def test_svm_training_and_centroid_rejection(self, tmp_path):
        rng = np.random.RandomState(42)
        # Generate distinct synthetic clusters on unit hypersphere
        center_a = rng.randn(512)
        center_a /= np.linalg.norm(center_a)

        center_b = rng.randn(512)
        center_b /= np.linalg.norm(center_b)

        samples_a = [center_a + 0.05 * rng.randn(512) for _ in range(20)]
        samples_b = [center_b + 0.05 * rng.randn(512) for _ in range(20)]

        X = np.vstack(samples_a + samples_b)
        y = np.array([0] * 20 + [1] * 20)

        # Fit normalizer strictly on training data
        scaler = Normalizer(norm="l2")
        X_norm = scaler.fit_transform(X)

        svc = SVC(kernel="rbf", probability=True, random_state=42)
        svc.fit(X_norm, y)

        # Centroids
        centroid_a = np.mean(X_norm[:20], axis=0)
        centroid_a /= np.linalg.norm(centroid_a)
        centroid_b = np.mean(X_norm[20:], axis=0)
        centroid_b /= np.linalg.norm(centroid_b)
        centroids = np.vstack([centroid_a, centroid_b])

        # Test known sample prediction
        test_known = scaler.transform((center_a + 0.02 * rng.randn(512)).reshape(1, -1))
        pred = svc.predict(test_known)[0]
        prob = svc.predict_proba(test_known)[0]
        cos_sim = float(np.max(np.dot(centroids, test_known.T)))

        assert pred == 0
        assert prob[0] > 0.60
        assert cos_sim > 0.80

        # Test distant orthogonal unknown sample rejection
        unknown_sample = rng.randn(512)
        unknown_sample /= np.linalg.norm(unknown_sample)
        # Ensure it is far from both centroids
        unknown_sample -= np.dot(unknown_sample, centroid_a) * centroid_a
        unknown_sample -= np.dot(unknown_sample, centroid_b) * centroid_b
        unknown_sample /= np.linalg.norm(unknown_sample)

        unknown_norm = scaler.transform(unknown_sample.reshape(1, -1))
        max_sim = float(np.max(np.dot(centroids, unknown_norm.T)))
        assert max_sim < 0.65  # Correctly rejected by similarity threshold


class TestFastAPIBiometricsService:
    """Tests for FastAPI endpoints."""

    def test_health_endpoint(self):
        with TestClient(app) as client:
            resp = client.get("/health")
            assert resp.status_code == 200
            data = resp.json()
            assert data["status"] == "UP"
            assert "models" in data

    def test_auth_required_on_api_endpoints(self):
        with TestClient(app) as client:
            resp = client.post(
                "/api/v1/predict",
                files={"file": ("corrupt.txt", b"not an image", "text/plain")},
            )
            assert resp.status_code == 401

    def test_predict_invalid_image(self):
        with TestClient(app) as client:
            resp = client.post(
                "/api/v1/predict",
                headers=AUTH_HEADERS,
                files={"file": ("corrupt.txt", b"not an image", "text/plain")},
            )
            assert resp.status_code == 400

    def test_predict_blank_image_no_face(self):
        with TestClient(app) as client:
            blank = np.zeros((160, 160, 3), dtype=np.uint8)
            success, encoded = cv2.imencode(".jpg", blank)
            assert success

            resp = client.post(
                "/api/v1/predict",
                headers=AUTH_HEADERS,
                files={"file": ("blank.jpg", encoded.tobytes(), "image/jpeg")},
            )
            assert resp.status_code == 200
            data = resp.json()
            assert data["face_detected"] is False

    def test_verify_1to1_statuses_and_no_identity_leak(self):
        import matplotlib
        grace_path = Path(matplotlib.get_data_path()) / "sample_data" / "grace_hopper.jpg"
        unknown_path = Path(__file__).resolve().parent / "test_unknown_face.jpg"
        if not grace_path.exists() or not unknown_path.exists():
            pytest.skip("Portrait fixtures not found.")

        with TestClient(app) as client:
            # 1. Unenrolled employee -> NOT_ENROLLED
            resp_unenrolled = client.post(
                "/api/v1/verify",
                headers=AUTH_HEADERS,
                data={"expected_staff_id": "EMP999"},
                files={"file": ("face.jpg", unknown_path.read_bytes(), "image/jpeg")},
            )
            assert resp_unenrolled.status_code == 200
            d_un = resp_unenrolled.json()
            assert d_un["match"] is False
            assert d_un["status"] == "NOT_ENROLLED"
            assert d_un["verified_staff_id"] is None
            assert d_un["verified_staff_name"] is None

            # 2. Wrong person submitted for EMP004 Sujay -> NOT_VERIFIED and NO name leak
            resp_wrong = client.post(
                "/api/v1/verify",
                headers=AUTH_HEADERS,
                data={"expected_staff_id": "EMP004", "expected_staff_name": "Sujay"},
                files={"file": ("grace.jpg", grace_path.read_bytes(), "image/jpeg")},
            )
            assert resp_wrong.status_code == 200
            d_wrong = resp_wrong.json()
            assert d_wrong["match"] is False
            assert d_wrong["status"] in ("NOT_VERIFIED", "LOW_CONFIDENCE")
            assert d_wrong["verified_staff_id"] is None
            assert d_wrong["verified_staff_name"] is None

            # 3. Direct 1:1 embedding match via verify_employee_1to1 with enrolled template -> VERIFIED
            from src.api import app_state, verify_employee_1to1
            import cv2, numpy as np
            im = cv2.imread(str(grace_path))
            dets = app_state["detector"].detect_faces(im)
            assert dets
            crop = app_state["detector"].crop_face_with_margin(im, dets[0]["box"], margin=0.25, target_size=(160, 160))[0]
            feat = app_state["facenet_extractor"].extract_features(crop)
            feat = feat / max(1e-7, float(np.linalg.norm(feat)))
            d_ok = verify_employee_1to1(
                probe_embedding=feat,
                expected_staff_id="EMP_TMP",
                expected_staff_name="Grace",
                enrolled_embeddings=[feat.tolist()],
            )
            assert d_ok["match"] is True
            assert d_ok["status"] == "VERIFIED"
            assert "matching_ms" in d_ok

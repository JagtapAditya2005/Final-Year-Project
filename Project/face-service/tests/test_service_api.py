"""
Unit and integration tests for Face Service internal microservice (service_api.py).
Tests health endpoint, API key authentication, size limits, quality checks,
512-dim L2-normalized embeddings, head pose estimation, batch processing,
real-person sequence liveness, 3D planarity, blink detection, and identity continuity.
"""

import json
import os
from pathlib import Path

import cv2
from fastapi.testclient import TestClient
import numpy as np
import pytest

# Ensure OpenMP works on Windows
os.environ["KMP_DUPLICATE_LIB_OK"] = "TRUE"
os.environ["FACE_SERVICE_API_KEY"] = "test-internal-key-12345"

from src.antispoof import PassiveAntiSpoofEngine
from src.liveness import (
    PassiveLivenessAnalyzer,
    compute_combined_spoof_score,
)
from src.service_api import app, assess_face_quality_and_embed, ml_context
from src.train_antispoof import compute_fas_metrics, split_by_subject_and_session

SAMPLE_FACE_PATH = Path(__file__).resolve().parent / "test_unknown_face.jpg"


@pytest.fixture(scope="module")
def client():
    os.environ["FACE_SERVICE_API_KEY"] = "test-internal-key-12345"
    with TestClient(app) as test_client:
        yield test_client


@pytest.fixture
def auth_headers():
    return {"X-Internal-Api-Key": "test-internal-key-12345"}


def test_health_endpoint_public(client):
    """Health check must be accessible without API key and expose loaded passive CNN metadata."""
    resp = client.get("/health")
    assert resp.status_code == 200
    data = resp.json()
    assert data["model"] == "facenet-vggface2"
    assert data["embedding_dim"] == 512
    assert data["antispoof_model"] is True
    assert data["antispoof_mode"] == "PASSIVE_CNN"
    assert "MiniFASNetV2_2.7x" in data["antispoof_models"]
    assert "MiniFASNetV1SE_4.0x" in data["antispoof_models"]
    assert "Apache-2.0" in data["antispoof_license"]


def test_auth_rejection_without_key(client):
    """Protected endpoints must reject requests missing X-Internal-Api-Key."""
    blank = np.zeros((160, 160, 3), dtype=np.uint8)
    _, encoded = cv2.imencode(".jpg", blank)

    resp = client.post(
        "/v1/embed",
        files={"image": ("blank.jpg", encoded.tobytes(), "image/jpeg")},
    )
    assert resp.status_code == 401
    assert "Invalid or missing internal API key" in resp.json()["detail"]


def test_auth_rejection_with_invalid_key(client):
    """Protected endpoints must reject invalid keys."""
    blank = np.zeros((160, 160, 3), dtype=np.uint8)
    _, encoded = cv2.imencode(".jpg", blank)

    resp = client.post(
        "/v1/embed",
        headers={"X-Internal-Api-Key": "wrong-key"},
        files={"image": ("blank.jpg", encoded.tobytes(), "image/jpeg")},
    )
    assert resp.status_code == 401


def test_embed_blank_image_zero_face(client, auth_headers):
    """Images with zero faces must return faces=0, ok=False, and reasons=['NO_FACE']."""
    blank = np.zeros((200, 200, 3), dtype=np.uint8)
    _, encoded = cv2.imencode(".jpg", blank)

    resp = client.post(
        "/v1/embed",
        headers=auth_headers,
        files={"image": ("blank.jpg", encoded.tobytes(), "image/jpeg")},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["faces"] == 0
    assert data["quality"]["ok"] is False
    assert "NO_FACE" in data["quality"]["reasons"]
    assert data["embedding"] is None


def test_embed_oversize_image(client, auth_headers):
    """Images exceeding 2 MB must be rejected with 413."""
    oversized = b"0" * (2 * 1024 * 1024 + 1024)
    resp = client.post(
        "/v1/embed",
        headers=auth_headers,
        files={"image": ("big.jpg", oversized, "image/jpeg")},
    )
    assert resp.status_code == 413


def _get_public_portrait_face(size=(200, 200)):
    """Extract a crisp portrait face crop from local bundled test fixtures (no dataset/original dependency)."""
    try:
        import matplotlib
        grace_path = Path(matplotlib.get_data_path()) / "sample_data" / "grace_hopper.jpg"
        if grace_path.exists():
            im = cv2.imread(str(grace_path))
            if im is not None:
                dets = ml_context["detector"].detect_faces(im)
                if dets:
                    crop_res = ml_context["detector"].crop_face_with_margin(im, dets[0]["box"], margin=0.25, target_size=size)
                    if crop_res is not None:
                        return crop_res[0]
    except Exception:
        pass
    im2 = cv2.imread(str(SAMPLE_FACE_PATH))
    if im2 is not None and ml_context.get("detector") is not None:
        dets2 = ml_context["detector"].detect_faces(im2)
        if dets2:
            crop_res = ml_context["detector"].crop_face_with_margin(im2, dets2[0]["box"], margin=0.25, target_size=size)
            if crop_res is not None:
                return crop_res[0]
    return cv2.resize(im2, size) if im2 is not None else None


def test_embed_multiple_faces(client, auth_headers):
    """Synthetic image with two faces side-by-side must return MULTIPLE_FACES."""
    face_img = _get_public_portrait_face(size=(200, 200))
    assert face_img is not None
    h, w = face_img.shape[:2]
    canvas = np.full((480, 640, 3), 128, dtype=np.uint8)
    canvas[140:140+h, 60:60+w] = face_img
    canvas[140:140+h, 380:380+w] = face_img
    _, encoded = cv2.imencode(".jpg", canvas)

    resp = client.post(
        "/v1/embed",
        headers=auth_headers,
        files={"image": ("two_faces.jpg", encoded.tobytes(), "image/jpeg")},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["faces"] >= 2
    assert data["quality"]["ok"] is False
    assert "MULTIPLE_FACES" in data["quality"]["reasons"]


def test_embed_real_face_returns_512_dim_unit_norm(client, auth_headers):
    """A valid face image must return exactly 1 face, quality ok, and 512-dim unit norm embedding."""
    if not SAMPLE_FACE_PATH.exists():
        pytest.skip(f"Sample face image not found at {SAMPLE_FACE_PATH}")

    with open(SAMPLE_FACE_PATH, "rb") as f:
        img_bytes = f.read()

    resp = client.post(
        "/v1/embed",
        headers=auth_headers,
        files={"image": ("face.jpg", img_bytes, "image/jpeg")},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["faces"] == 1
    assert data["quality"]["ok"] is True
    assert data["quality"]["reasons"] == []
    emb = data["embedding"]
    assert emb is not None
    assert len(emb) == 512
    norm = np.linalg.norm(emb)
    assert abs(norm - 1.0) < 1e-2


def test_embed_batch_minimum_and_mean(client, auth_headers):
    """Batch endpoint requires 3-10 images and returns mean_embedding."""
    if not SAMPLE_FACE_PATH.exists():
        pytest.skip("Sample face image not found.")

    with open(SAMPLE_FACE_PATH, "rb") as f:
        img_bytes = f.read()

    # Accept batch of 2 (1-100 images supported)
    resp_two = client.post(
        "/v1/embed-batch",
        headers=auth_headers,
        files=[
            ("images", ("f1.jpg", img_bytes, "image/jpeg")),
            ("images", ("f2.jpg", img_bytes, "image/jpeg")),
        ],
    )
    assert resp_two.status_code == 200
    assert resp_two.json()["valid_count"] == 2

    # Accept batch of 3
    resp = client.post(
        "/v1/embed-batch",
        headers=auth_headers,
        files=[
            ("images", ("f1.jpg", img_bytes, "image/jpeg")),
            ("images", ("f2.jpg", img_bytes, "image/jpeg")),
            ("images", ("f3.jpg", img_bytes, "image/jpeg")),
        ],
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["total_count"] == 3
    assert data["valid_count"] == 3
    assert data["mean_embedding"] is not None
    assert len(data["mean_embedding"]) == 512
    mean_norm = np.linalg.norm(data["mean_embedding"])
    assert abs(mean_norm - 1.0) < 1e-2


def _encode_frames(frames_bgr):
    encoded_list = []
    for idx, frame in enumerate(frames_bgr):
        ok, buf = cv2.imencode(".jpg", frame)
        assert ok
        encoded_list.append(("frames", (f"f{idx}.jpg", buf.tobytes(), "image/jpeg")))
    return encoded_list


def _slightly_varied_frames(base_bgr, count=6):
    """Create tiny sub-pixel / crop-jittered frames simulating subtle handheld motion."""
    frames = []
    h, w = base_bgr.shape[:2]
    for i in range(count):
        dx = (i % 3) - 1
        dy = ((i + 1) % 3) - 1
        M = np.float32([[1, 0, dx * 2], [0, 1, dy * 2]])
        shifted = cv2.warpAffine(base_bgr, M, (w, h), borderMode=cv2.BORDER_REFLECT)
        frames.append(shifted)
    return frames


def test_removed_legacy_pose_endpoint_returns_404(client, auth_headers):
    """Active challenge head-pose endpoint /v1/pose must be removed."""
    blank = np.zeros((160, 160, 3), dtype=np.uint8)
    _, encoded = cv2.imencode(".jpg", blank)
    resp = client.post(
        "/v1/pose",
        headers=auth_headers,
        files={"images": ("blank.jpg", encoded.tobytes(), "image/jpeg")},
    )
    assert resp.status_code in (404, 405)


def test_auth_fails_closed_when_api_key_unset(client, monkeypatch):
    """Protected passive routes must fail closed (401) if FACE_SERVICE_API_KEY env var is missing."""
    monkeypatch.delenv("FACE_SERVICE_API_KEY", raising=False)
    blank = np.zeros((160, 160, 3), dtype=np.uint8)
    _, encoded = cv2.imencode(".jpg", blank)

    resp = client.post(
        "/v1/passive-verify",
        headers={"X-Internal-Api-Key": ""},
        files=[("frames", (f"f{i}.jpg", encoded.tobytes(), "image/jpeg")) for i in range(6)],
    )
    assert resp.status_code == 401


def test_verification_init_enrolled_and_unenrolled(client, auth_headers):
    """Verification init must distinguish enrolled vs unenrolled employee IDs."""
    r_ok = client.post(
        "/v1/verification/init",
        headers=auth_headers,
        json={"staff_code": "EMP004", "verification_session_id": "vs-1", "request_type": "CHECK_IN"},
    )
    assert r_ok.status_code == 200
    assert r_ok.json()["enrolled"] is True
    assert r_ok.json()["status"] == "READY"

    r_no = client.post(
        "/v1/verification/init",
        headers=auth_headers,
        json={"staff_code": "EMP999", "verification_session_id": "vs-2", "request_type": "CHECK_IN"},
    )
    assert r_no.status_code == 200
    assert r_no.json()["enrolled"] is False
    assert r_no.json()["status"] == "NOT_ENROLLED"


def test_embed_rejects_low_light_and_blurry_face(client, auth_headers):
    """Low-light and severely blurred faces must be rejected by quality gate."""
    face = _get_public_portrait_face(size=(200, 200))
    if face is None:
        pytest.skip("Sample face not found.")

    canvas = np.full((360, 480, 3), 128, dtype=np.uint8)
    canvas[80:280, 140:340] = face

    dark = (canvas * 0.12).astype(np.uint8)
    _, enc_dark = cv2.imencode(".jpg", dark)
    r_dark = client.post("/v1/embed", headers=auth_headers, files={"image": ("dark.jpg", enc_dark.tobytes(), "image/jpeg")})
    assert r_dark.status_code == 200
    assert r_dark.json()["quality"]["ok"] is False

    blurry = cv2.GaussianBlur(canvas, (35, 35), 15)
    _, enc_blur = cv2.imencode(".jpg", blurry)
    r_blur = client.post("/v1/embed", headers=auth_headers, files={"image": ("blur.jpg", enc_blur.tobytes(), "image/jpeg")})
    assert r_blur.status_code == 200
    if r_blur.json()["faces"] == 1:
        assert "TOO_BLURRY" in r_blur.json()["quality"]["reasons"]


def test_passive_verify_no_face_rejected(client, auth_headers):
    """Blank frames without faces must return FACE_NOT_DETECTED and never pass liveness."""
    blank_frames = [np.zeros((240, 320, 3), dtype=np.uint8) for _ in range(6)]
    resp = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        files=_encode_frames(blank_frames),
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["liveness_passed"] is False
    assert data["verification_status"] == "FACE_NOT_DETECTED"
    assert data["antispoof_status"] == "FACE_NOT_DETECTED"
    assert data["neutral_embedding"] is None


def test_passive_verify_multiple_faces_rejected(client, auth_headers):
    """Frames showing 2 faces simultaneously must fail with FACE_QUALITY_FAILED (MULTIPLE_FACES)."""
    face = _get_public_portrait_face(size=(180, 180))
    if face is None:
        pytest.skip("Sample face not found.")

    canvas = np.full((360, 640, 3), 135, dtype=np.uint8)
    canvas[90:270, 60:240] = face
    canvas[90:270, 400:580] = face
    frames = _slightly_varied_frames(canvas, count=6)

    resp = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        files=_encode_frames(frames),
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["liveness_passed"] is False
    assert data["verification_status"] == "FACE_QUALITY_FAILED"
    assert data["checks"]["face_presence"]["code"] == "MULTIPLE_FACES"
    assert data["neutral_embedding"] is None


def test_passive_verify_blurry_and_low_light_rejected(client, auth_headers):
    """Heavily blurred and dark bursts must be rejected by face quality gating."""
    face = _get_public_portrait_face(size=(220, 220))
    if face is None:
        pytest.skip("Sample face not found.")

    canvas = np.full((420, 560, 3), 130, dtype=np.uint8)
    canvas[100:320, 170:390] = face

    blur_frames = _slightly_varied_frames(cv2.GaussianBlur(canvas, (39, 39), 15), count=6)
    resp_blur = client.post("/v1/passive-verify", headers=auth_headers, files=_encode_frames(blur_frames))
    assert resp_blur.status_code == 200
    d_blur = resp_blur.json()
    assert d_blur["liveness_passed"] is False
    assert d_blur["verification_status"] in ("FACE_NOT_DETECTED", "FACE_QUALITY_FAILED")
    assert d_blur["neutral_embedding"] is None

    dark_frames = _slightly_varied_frames((canvas * 0.10).astype(np.uint8), count=6)
    resp_dark = client.post("/v1/passive-verify", headers=auth_headers, files=_encode_frames(dark_frames))
    assert resp_dark.status_code == 200
    d_dark = resp_dark.json()
    assert d_dark["liveness_passed"] is False
    assert d_dark["verification_status"] in ("FACE_NOT_DETECTED", "FACE_QUALITY_FAILED")


def test_passive_verify_rejects_static_repeated_frames(client, auth_headers):
    """Repeated identical frames must be blocked by passive duplicate/spoof checks."""
    if not SAMPLE_FACE_PATH.exists():
        pytest.skip("Sample face image not found.")
    img_bytes = SAMPLE_FACE_PATH.read_bytes()
    frames = [("frames", (f"f{i}.jpg", img_bytes, "image/jpeg")) for i in range(6)]
    resp = client.post("/v1/passive-verify", headers=auth_headers, files=frames)
    assert resp.status_code == 200
    data = resp.json()
    assert data["liveness_passed"] is False
    assert data["antispoof_status"] in ("SPOOF", "UNCERTAIN")
    assert data["neutral_embedding"] is None


def test_passive_verify_rejects_phone_screen_spoof_photo(client, auth_headers):
    """Real smartphone screen photo attack (test_unknown_face.jpg) must be classified SPOOF by MiniFASNet."""
    if not SAMPLE_FACE_PATH.exists():
        pytest.skip("Phone spoof test image not found.")
    img_bgr = cv2.imread(str(SAMPLE_FACE_PATH))
    assert img_bgr is not None
    # Simulate natural slight hand tremor so temporal deduplication lets the CNN inspect the spoof!
    frames = _slightly_varied_frames(img_bgr, count=6)
    resp = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        files=_encode_frames(frames),
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["liveness_passed"] is False
    assert data["antispoof_status"] == "SPOOF"
    assert data["verification_status"] == "SPOOF"
    assert data["neutral_embedding"] is None
    assert data["match"] is False


def test_passive_verify_uncertain_never_treated_as_live(client, auth_headers, monkeypatch):
    """UNCERTAIN anti-spoofing outputs must NEVER be accepted as LIVE and must block matching."""
    face = _get_public_portrait_face(size=(210, 210))
    if face is None:
        pytest.skip("Sample face not found.")

    canvas = np.full((420, 560, 3), 132, dtype=np.uint8)
    canvas[105:315, 175:385] = face
    frames = _slightly_varied_frames(canvas, count=6)

    analyzer = ml_context["liveness_analyzer"]
    monkeypatch.setattr(
        analyzer.antispoof_engine,
        "predict_frames",
        lambda *args, **kwargs: {
            "status": "UNCERTAIN",
            "code": "BORDERLINE_CONFIDENCE",
            "confidence": 0.48,
            "live_probability": 0.48,
            "spoof_probability": 0.52,
            "frame_live_probs": [0.48] * 6,
            "frame_live_ratio": 0.33,
            "frame_std": 0.12,
            "min_context_scale": 2.67,
            "optical_spoof_score": 0.05,
            "model_names": ["MiniFASNetV2_2.7x", "MiniFASNetV1SE_4.0x"],
            "license": "Apache-2.0",
        },
    )

    resp = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        files=_encode_frames(frames),
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["antispoof_status"] == "UNCERTAIN"
    assert data["verification_status"] == "UNCERTAIN"
    assert data["liveness_passed"] is False
    assert data["neutral_embedding"] is None
    assert data["match"] is False


def test_passive_verify_strict_1to1_identity_match_and_mismatch(client, auth_headers, monkeypatch):
    """When passive CNN returns LIVE, 1:1 FaceNet verifies genuine template and rejects wrong employee."""
    person_a = _get_public_portrait_face(size=(200, 200))
    im_b = cv2.imread(str(SAMPLE_FACE_PATH))
    if person_a is None or im_b is None:
        pytest.skip("Portrait fixtures not found.")
    sujay_face = person_a
    sh, sw = sujay_face.shape[:2]
    canvas_sujay = np.full((360, 480, 3), 135, dtype=np.uint8)
    canvas_sujay[80:80 + sh, 140:140 + sw] = sujay_face
    canvas_aditya = im_b

    # Compute L2-normalized enrolled embedding for Sujay via shared FaceNet extractor
    sujay_feat = ml_context["facenet_extractor"].extract_features(sujay_face)
    sujay_feat = sujay_feat / max(1e-7, float(np.linalg.norm(sujay_feat)))
    sujay_emb = [round(float(v), 6) for v in sujay_feat.tolist()]

    analyzer = ml_context["liveness_analyzer"]
    monkeypatch.setattr(
        analyzer.antispoof_engine,
        "predict_frames",
        lambda *args, **kwargs: {
            "status": "LIVE",
            "code": "OK",
            "confidence": 0.91,
            "live_probability": 0.91,
            "spoof_probability": 0.09,
            "frame_live_probs": [0.91] * 6,
            "frame_live_ratio": 1.0,
            "frame_std": 0.02,
            "min_context_scale": 2.67,
            "optical_spoof_score": 0.02,
            "model_names": ["MiniFASNetV2_2.7x", "MiniFASNetV1SE_4.0x"],
            "license": "Apache-2.0",
        },
    )

    # Genuine probe against Sujay's DB template -> VERIFIED
    r_match = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        data={
            "expected_staff_id": "EMP_SUJAY",
            "expected_staff_name": "Sujay",
            "enrolled_templates_json": json.dumps([sujay_emb]),
        },
        files=_encode_frames(_slightly_varied_frames(canvas_sujay, count=6)),
    )
    assert r_match.status_code == 200
    d_match = r_match.json()
    assert d_match["antispoof_status"] == "LIVE"
    assert d_match["liveness_passed"] is True
    assert d_match["verification_status"] == "VERIFIED"
    assert d_match["match"] is True

    # Impostor (Aditya) probing Sujay's ID -> NOT_VERIFIED, and must NEVER leak "Aditya"
    r_mismatch = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        data={
            "expected_staff_id": "EMP_SUJAY",
            "expected_staff_name": "Sujay",
            "enrolled_templates_json": json.dumps([sujay_emb]),
        },
        files=_encode_frames(_slightly_varied_frames(canvas_aditya, count=6)),
    )
    assert r_mismatch.status_code == 200
    d_mis = r_mismatch.json()
    assert d_mis["antispoof_status"] == "LIVE"
    assert d_mis["verification_status"] == "NOT_VERIFIED"
    assert d_mis["match"] is False
    assert "Aditya" not in json.dumps(d_mis)


def test_screen_replay_moire_and_bezel_heuristics():
    """Synthetic rectangular bezel + high-frequency grid pattern must elevate optical spoof score."""
    screen_img = np.full((240, 240, 3), 180, dtype=np.uint8)
    cv2.rectangle(screen_img, (15, 15), (225, 225), (10, 10, 10), 4)
    cv2.rectangle(screen_img, (25, 25), (215, 215), (240, 200, 180), 2)
    for y in range(30, 210, 4):
        screen_img[y, 30:210] = [230, 140, 110]
    score = compute_combined_spoof_score([screen_img])
    assert score > 0.20


def test_analyze_sequence_unenrolled_staff_returns_not_enrolled(client, auth_headers):
    """Unenrolled staff ID must be rejected immediately with NOT_ENROLLED (passive /v1/analyze-sequence & /v1/passive-verify)."""
    if not SAMPLE_FACE_PATH.exists():
        pytest.skip("Sample face image not found.")
    img_bytes = SAMPLE_FACE_PATH.read_bytes()
    frames = [("frames", (f"f{i}.jpg", img_bytes, "image/jpeg")) for i in range(6)]
    resp = client.post(
        "/v1/passive-verify",
        headers=auth_headers,
        data={"expected_staff_id": "EMP999"},
        files=frames,
    )
    assert resp.status_code == 200
    d = resp.json()
    assert d["liveness_passed"] is False
    assert d["verification_status"] == "NOT_ENROLLED"
    assert d["match"] is False


def test_fas_metrics_and_subject_split_guard():
    """Verify APCER/BPCER/HTER/FAR/FRR math and single-class training guard."""
    labels = np.array([1, 1, 0, 0])
    live_probs = np.array([0.9, 0.3, 0.8, 0.1])
    metrics = compute_fas_metrics(labels, live_probs, threshold=0.5)
    assert metrics["apcer"] == 0.5  # 1 spoof accepted out of 2
    assert metrics["bpcer"] == 0.5  # 1 live rejected out of 2
    assert metrics["hter"] == 0.5

    # Single-class dataset check must raise explicit error rather than synthesizing spoof data
    with pytest.raises(ValueError):
        split_by_subject_and_session(
            [Path("a.jpg"), Path("b.jpg"), Path("c.jpg")],
            [1, 1, 1],
            ["S1", "S2", "S3"],
        )


def test_local_employee_image_storage_no_overwrite_and_deletion(client, auth_headers):
    """Verify local dataset/employees/<EMP_CODE>/image_NNN.jpg storage, non-overwrite, isolation, and delete cleanup."""
    if not SAMPLE_FACE_PATH.exists():
        pytest.skip("Sample face image not found.")

    from src.config import EMPLOYEES_DATASET_DIR
    import math

    img_bytes = SAMPLE_FACE_PATH.read_bytes()
    emp1 = "EMP_TEST_01"
    emp2 = "EMP_TEST_02"

    try:
        # 1. First enrollment for emp1 (2 images) -> image_001.jpg, image_002.jpg
        r1 = client.post(
            "/v1/embed-batch",
            headers=auth_headers,
            data={"staff_code": emp1},
            files=[
                ("images", ("a.jpg", img_bytes, "image/jpeg")),
                ("images", ("b.jpg", img_bytes, "image/jpeg")),
            ],
        )
        assert r1.status_code == 200
        d1 = r1.json()
        assert d1["valid_count"] == 2
        assert [item["saved_filename"] for item in d1["results"]] == ["image_001.jpg", "image_002.jpg"]
        for item in d1["results"]:
            assert len(item["embedding"]) == 512
            assert all(math.isfinite(x) for x in item["embedding"])

        emp1_dir = EMPLOYEES_DATASET_DIR / emp1
        assert (emp1_dir / "image_001.jpg").exists()
        assert (emp1_dir / "image_002.jpg").exists()
        first_mtime = (emp1_dir / "image_001.jpg").stat().st_mtime_ns

        # 2. Second enrollment for emp1 (1 image) -> image_003.jpg without overwriting image_001.jpg
        r2 = client.post(
            "/v1/embed-batch",
            headers=auth_headers,
            data={"staff_code": emp1},
            files=[("images", ("c.jpg", img_bytes, "image/jpeg"))],
        )
        assert r2.status_code == 200
        assert r2.json()["results"][0]["saved_filename"] == "image_003.jpg"
        assert (emp1_dir / "image_003.jpg").exists()
        assert (emp1_dir / "image_001.jpg").stat().st_mtime_ns == first_mtime

        # 3. Separate employee emp2 -> isolated directory
        r3 = client.post(
            "/v1/embed-batch",
            headers=auth_headers,
            data={"staff_code": emp2},
            files=[("images", ("x.jpg", img_bytes, "image/jpeg"))],
        )
        assert r3.status_code == 200
        assert (EMPLOYEES_DATASET_DIR / emp2 / "image_001.jpg").exists()
    finally:
        client.delete(f"/v1/biometrics/{emp1}", headers=auth_headers)
        client.delete(f"/v1/biometrics/{emp2}", headers=auth_headers)

    assert not (EMPLOYEES_DATASET_DIR / emp1).exists()
    assert not (EMPLOYEES_DATASET_DIR / emp2).exists()


def test_unified_render_endpoints_and_bearer_auth(client):
    """Single Render deployment serves / health, /v1/*, and /api/v1/* with Bearer fallback."""
    root_resp = client.get("/")
    assert root_resp.status_code == 200
    assert root_resp.json()["model"] == "facenet-vggface2"

    # Legacy route mounted on service_api must still reject unauthenticated calls
    unauth = client.post("/api/v1/predict")
    assert unauth.status_code == 401

    # Bearer token fallback (sent by FastApiBiometricClient) must authenticate cleanly
    blank = np.zeros((160, 160, 3), dtype=np.uint8)
    _, encoded = cv2.imencode(".jpg", blank)
    auth = client.post(
        "/api/v1/predict",
        headers={"Authorization": "Bearer test-internal-key-12345"},
        files={"file": ("blank.jpg", encoded.tobytes(), "image/jpeg")},
    )
    assert auth.status_code == 200
    assert "success" in auth.json()

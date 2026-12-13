"""
Internal FastAPI Microservice for Biometric Processing, Liveness & 1:1 Verification.
Provides stateless face detection, multi-modal liveness pose estimation, FaceNet 512-dim
embedding extraction, quality validation, and strict 1:1 employee verification.

Reachable internally ONLY via X-Internal-Api-Key header authentication.
"""

from contextlib import asynccontextmanager
import hmac
import json
import logging
import math
import os
from pathlib import Path
import re
import shutil
import threading
import time
from typing import Dict, List, Optional, Tuple

import cv2
from fastapi import FastAPI, File, Form, HTTPException, Request, UploadFile, status
from fastapi.responses import JSONResponse
import numpy as np
from pydantic import BaseModel
from starlette.concurrency import run_in_threadpool

from src.config import (
    CROP_MARGIN,
    EMPLOYEES_DATASET_DIR,
    ENROLLMENT_BLUR_THRESHOLD,
    ENROLLMENT_MAX_BRIGHTNESS,
    ENROLLMENT_MIN_BRIGHTNESS,
    FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    TARGET_CROP_SIZE,
)
from src.antispoof import PassiveAntiSpoofEngine
from src.liveness import PassiveLivenessAnalyzer
from src.utils import FaceNetFeatureExtractor, MediaPipeFaceDetector
import src.api as legacy_api

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("service_api")

MAX_FILE_SIZE_BYTES = 2 * 1024 * 1024  # 2 MB limit per image
ALLOWED_MIME_TYPES = {"image/jpeg", "image/png", "image/webp", "application/octet-stream"}
MIN_FACE_RATIO = float(os.environ.get("MIN_FACE_RATIO", "0.03"))

_detector_lock = threading.Lock()
_landmarker_lock = threading.Lock()

ml_context: Dict = {
    "detector": None,
    "landmarker": None,
    "facenet_extractor": None,
    "antispoof_engine": None,
    "liveness_analyzer": None,
    "detector_error": None,
}


def get_expected_api_key() -> Optional[str]:
    return (
        os.environ.get("FACE_SERVICE_API_KEY", "").strip()
        or os.environ.get("BIOMETRIC_SERVICE_TOKEN", "").strip()
    )


def ensure_face_landmarker_model() -> Path:
    from src.config import MODELS_DIR
    model_path = MODELS_DIR / "face_landmarker.task"
    if not model_path.exists() or model_path.stat().st_size == 0:
        import urllib.request
        url = "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/latest/face_landmarker.task"
        logger.info("Downloading face_landmarker.task model...")
        urllib.request.urlretrieve(url, str(model_path))
    return model_path


@asynccontextmanager
async def lifespan(app: FastAPI):
    """Load detector, FaceLandmarker (num_faces=2 for multi-face check), and FaceNet once at startup."""
    logger.info("Initializing Face Service ML components...")
    try:
        ml_context["detector"] = MediaPipeFaceDetector()
        ml_context["detector_error"] = None
        logger.info("MediaPipe face detector loaded successfully.")
    except Exception as exc:
        ml_context["detector_error"] = str(exc)
        logger.error("Failed to initialize MediaPipeFaceDetector: %s", exc)

    try:
        from mediapipe.tasks import python as mp_python
        from mediapipe.tasks.python import vision as mp_vision
        lm_path = ensure_face_landmarker_model()
        base_opt = mp_python.BaseOptions(model_asset_path=str(lm_path))
        lm_opts = mp_vision.FaceLandmarkerOptions(
            base_options=base_opt,
            min_face_detection_confidence=0.3,
            num_faces=2,
        )
        ml_context["landmarker"] = mp_vision.FaceLandmarker.create_from_options(lm_opts)
        logger.info("MediaPipe FaceLandmarker (num_faces=2) loaded successfully.")
    except Exception as exc:
        logger.error("Failed to initialize FaceLandmarker: %s", exc)

    device_pref = os.environ.get("FACENET_DEVICE", "auto")
    try:
        ml_context["facenet_extractor"] = FaceNetFeatureExtractor(
            pretrained="vggface2",
            device=None if device_pref == "auto" else device_pref,
        )
        logger.info("FaceNet (InceptionResnetV1) feature extractor loaded successfully.")
    except Exception as exc:
        logger.error("Failed to initialize FaceNetFeatureExtractor: %s", exc)

    try:
        antispoof_device = os.environ.get("ANTISPOOF_DEVICE", "auto")
        ml_context["antispoof_engine"] = PassiveAntiSpoofEngine(
            device=None if antispoof_device == "auto" else antispoof_device,
        )
    except Exception as exc:
        logger.error("Failed to initialize PassiveAntiSpoofEngine: %s", exc)

    ml_context["liveness_analyzer"] = PassiveLivenessAnalyzer(
        detector=ml_context["detector"],
        facenet_extractor=ml_context["facenet_extractor"],
        antispoof_engine=ml_context["antispoof_engine"],
    )

    try:
        legacy_api.load_all_models(
            shared_detector=ml_context["detector"],
            shared_facenet=ml_context["facenet_extractor"],
        )
    except Exception as exc:
        logger.warning("Could not preload SVM models: %s", exc)

    yield

    if ml_context["detector"] is not None:
        try:
            ml_context["detector"].close()
        except Exception:
            pass
        ml_context["detector"] = None
        legacy_api.app_state["detector"] = None
    logger.info("Face Service shut down.")


app = FastAPI(
    title="Smart Attendance Face Service",
    description="Stateless ML microservice for face embedding, liveness, quality validation, and 1:1 verification",
    version="2.0.0",
    lifespan=lifespan,
)


@app.middleware("http")
async def verify_internal_api_key(request: Request, call_next):
    """Fail-closed internal API key authentication on all routes except health and docs."""
    path = request.url.path
    if path in ("/", "/health", "/docs", "/openapi.json", "/redoc"):
        return await call_next(request)

    expected_key = get_expected_api_key()
    api_key = request.headers.get("X-Internal-Api-Key", "").strip()
    if not api_key:
        auth_header = request.headers.get("Authorization", "").strip()
        if auth_header.lower().startswith("bearer "):
            api_key = auth_header[7:].strip()

    if not expected_key or not hmac.compare_digest(api_key, expected_key):
        return JSONResponse(
            status_code=status.HTTP_401_UNAUTHORIZED,
            content={"detail": "Invalid or missing internal API key."},
        )

    return await call_next(request)


def decode_and_validate_image(data: bytes, content_type: Optional[str] = None) -> np.ndarray:
    if len(data) > MAX_FILE_SIZE_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_CONTENT_TOO_LARGE,
            detail=f"Image exceeds maximum allowed size of {MAX_FILE_SIZE_BYTES // (1024 * 1024)} MB.",
        )
    if content_type and content_type.lower() not in ALLOWED_MIME_TYPES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unsupported image type '{content_type}'. Must be JPEG or PNG.",
        )

    arr = np.frombuffer(data, dtype=np.uint8)
    img_bgr = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img_bgr is None or img_bgr.size == 0:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Failed to decode image. File may be corrupted or not a valid image.",
        )
    return img_bgr


def estimate_pose_from_blazeface(image_bgr: np.ndarray) -> Tuple[int, float, float]:
    """Estimate head pose yaw and pitch angles in degrees using MediaPipe BlazeFace keypoints."""
    detector: MediaPipeFaceDetector = ml_context["detector"]
    if detector is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Detector not initialized.",
        )

    image_rgb = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2RGB)
    import mediapipe as mp
    mp_image = mp.Image(image_format=mp.ImageFormat.SRGB, data=image_rgb)
    with _detector_lock:
        detection_result = detector.detector.detect(mp_image)

    num_faces = len(detection_result.detections)
    if num_faces == 0:
        return 0, 0.0, 0.0

    det = detection_result.detections[0]
    if not hasattr(det, "keypoints") or len(det.keypoints) < 4:
        return num_faces, 0.0, 0.0

    kpts = det.keypoints
    re, le, nose, mouth = kpts[0], kpts[1], kpts[2], kpts[3]
    eye_mid_x = (re.x + le.x) / 2.0
    eye_mid_y = (re.y + le.y) / 2.0
    iod = math.hypot(re.x - le.x, re.y - le.y)
    if iod < 1e-4:
        return num_faces, 0.0, 0.0

    yaw_deg = round(((nose.x - eye_mid_x) / (iod / 2.0)) * 45.0, 1)
    face_height = abs(mouth.y - eye_mid_y)
    if face_height > 1e-4:
        expected_nose_y = eye_mid_y + (face_height * 0.45)
        pitch_deg = round(((nose.y - expected_nose_y) / face_height) * 60.0, 1)
    else:
        pitch_deg = 0.0

    return num_faces, yaw_deg, pitch_deg


def assess_face_quality_and_embed(
    image_bgr: np.ndarray,
    enforce_frontal_pose: bool = False,
) -> Tuple[int, Dict, Optional[List[float]]]:
    """
    Perform detection, face quality checks (single face, size, position, blur, lighting, pose),
    and FaceNet 512-dim normalized embedding extraction.
    """
    detector: MediaPipeFaceDetector = ml_context["detector"]
    extractor: FaceNetFeatureExtractor = ml_context["facenet_extractor"]
    if detector is None or extractor is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="ML models not initialized.",
        )

    img_h, img_w = image_bgr.shape[:2]
    with _detector_lock:
        dets = detector.detect_faces(image_bgr)
    num_faces = len(dets)

    reasons: List[str] = []
    if num_faces == 0:
        reasons.append("NO_FACE")
        return 0, {
            "ok": False,
            "reasons": reasons,
            "face_ratio": 0.0,
            "blur_score": 0.0,
            "brightness": 0.0,
        }, None

    if num_faces > 1:
        reasons.append("MULTIPLE_FACES")
        return num_faces, {
            "ok": False,
            "reasons": reasons,
            "face_ratio": 0.0,
            "blur_score": 0.0,
            "brightness": 0.0,
        }, None

    face_box = dets[0]["box"]
    fx, fy, fw, fh = face_box
    face_ratio = round(float((fw * fh) / max(1, img_w * img_h)), 4)

    if fw < 80 or fh < 80 or face_ratio < MIN_FACE_RATIO:
        reasons.append("TOO_SMALL")

    margin_px = 2
    if fx <= margin_px or fy <= margin_px or (fx + fw) >= (img_w - margin_px) or (fy + fh) >= (img_h - margin_px):
        reasons.append("FACE_CUT_OFF")

    if enforce_frontal_pose:
        _, yaw_deg, pitch_deg = estimate_pose_from_blazeface(image_bgr)
        if abs(yaw_deg) > 25.0 or abs(pitch_deg) > 25.0:
            reasons.append("POSE_NOT_FRONTAL")

    crop_res = detector.crop_face_with_margin(
        image_bgr, face_box, margin=CROP_MARGIN, target_size=TARGET_CROP_SIZE
    )
    if crop_res is None:
        if "TOO_SMALL" not in reasons:
            reasons.append("TOO_SMALL")
        cropped_bgr = cv2.resize(image_bgr, TARGET_CROP_SIZE)
    else:
        cropped_bgr = crop_res[0]

    gray_face = cv2.cvtColor(cropped_bgr, cv2.COLOR_BGR2GRAY)
    blur_score = round(float(cv2.Laplacian(gray_face, cv2.CV_64F).var()), 2)
    brightness = round(float(np.mean(gray_face)), 2)

    blur_limit = float(os.environ.get("BLUR_THRESHOLD", str(ENROLLMENT_BLUR_THRESHOLD)))
    if blur_score < blur_limit:
        reasons.append("TOO_BLURRY")

    if brightness < ENROLLMENT_MIN_BRIGHTNESS:
        reasons.append("TOO_DARK")
    elif brightness > ENROLLMENT_MAX_BRIGHTNESS:
        reasons.append("TOO_BRIGHT")

    is_ok = len(reasons) == 0
    embedding: Optional[List[float]] = None

    if is_ok:
        raw_feat = extractor.extract_features(cropped_bgr)
        norm = np.linalg.norm(raw_feat)
        normalized_feat = raw_feat / norm if norm > 1e-7 else raw_feat
        embedding = [round(float(v), 6) for v in normalized_feat.tolist()]

    return num_faces, {
        "ok": is_ok,
        "reasons": reasons,
        "face_ratio": face_ratio,
        "blur_score": blur_score,
        "brightness": brightness,
    }, embedding


class VerificationInitRequest(BaseModel):
    staff_code: str
    verification_session_id: str
    request_type: str = "CHECK_IN"
    has_db_template: bool = False


@app.get("/", tags=["System"])
@app.get("/health", tags=["System"])
async def health():
    engine: Optional[PassiveAntiSpoofEngine] = ml_context.get("antispoof_engine")
    has_antispoof_model = bool(engine and engine.loaded)
    models_ready = (
        ml_context["detector"] is not None
        and ml_context["facenet_extractor"] is not None
        and has_antispoof_model
    )
    device_str = str(ml_context["facenet_extractor"].device) if ml_context["facenet_extractor"] else "uninitialized"
    return {
        "status": "UP" if models_ready else "INITIALIZING",
        "model": "facenet-vggface2",
        "embedding_dim": 512,
        "detector": "mediapipe-blazeface",
        "detector_loaded": ml_context["detector"] is not None,
        "landmarker_loaded": ml_context["landmarker"] is not None,
        "detector_error": ml_context.get("detector_error"),
        "device": device_str,
        "antispoof_model": has_antispoof_model,
        "antispoof_mode": "PASSIVE_CNN",
        "antispoof_models": engine.model_names if engine else [],
        "antispoof_license": engine.license_name if engine else None,
    }


@app.post("/v1/verification/init", tags=["Verification"])
async def init_verification_session(req: VerificationInitRequest):
    """Pre-check employee enrollment readiness before capturing live verification frames."""
    enrolled = req.has_db_template or legacy_api.is_employee_enrolled(req.staff_code)
    return {
        "verification_session_id": req.verification_session_id,
        "staff_code": req.staff_code.strip().upper(),
        "request_type": req.request_type,
        "enrolled": enrolled,
        "status": "READY" if enrolled else "NOT_ENROLLED",
    }


@app.post("/v1/embed", tags=["Face Processing"])
async def extract_face_embedding(image: UploadFile = File(...)):
    data = await image.read()
    img_bgr = decode_and_validate_image(data, image.content_type)
    faces, quality, embedding = await run_in_threadpool(assess_face_quality_and_embed, img_bgr)
    return {
        "faces": faces,
        "quality": quality,
        "embedding": embedding,
    }


def _validate_employee_code(staff_code: str) -> str:
    clean = (staff_code or "").strip().upper()
    if not re.fullmatch(r"[A-Z0-9_-]{2,32}", clean):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid employee ID format. Expected 2-32 alphanumeric/underscore/hyphen characters.",
        )
    return clean


def _next_image_index(emp_dir: Path) -> int:
    if not emp_dir.exists():
        return 1
    max_idx = 0
    for item in emp_dir.iterdir():
        if item.is_file():
            match = re.fullmatch(r"image_(\d+)\.jpg", item.name, re.IGNORECASE)
            if match:
                max_idx = max(max_idx, int(match.group(1)))
    return max_idx + 1


def _is_valid_embedding(embedding: Optional[List[float]], expected_dim: int = 512) -> bool:
    if not embedding or len(embedding) != expected_dim:
        return False
    return all(isinstance(v, (int, float)) and math.isfinite(float(v)) for v in embedding)


@app.post("/v1/embed-batch", tags=["Face Processing"])
async def extract_face_embedding_batch(
    images: List[UploadFile] = File(...),
    staff_code: Optional[str] = Form(None),
):
    if len(images) < 1 or len(images) > 100:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Batch size must be between 1 and 100 images. Received {len(images)}.",
        )

    clean_staff_code = _validate_employee_code(staff_code) if staff_code else None

    decoded_imgs: List[Tuple[Optional[str], bytes, np.ndarray]] = []
    for img_file in images:
        data = await img_file.read()
        img_bgr = decode_and_validate_image(data, img_file.content_type)
        decoded_imgs.append((img_file.filename, data, img_bgr))

    def _process_batch():
        results = []
        valid_embeddings: List[np.ndarray] = []
        emp_dir: Optional[Path] = None
        next_idx = 1

        if clean_staff_code:
            emp_dir = (EMPLOYEES_DATASET_DIR / clean_staff_code).resolve()
            base_dir = EMPLOYEES_DATASET_DIR.resolve()
            if base_dir not in emp_dir.parents:
                raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid employee dataset path.")
            emp_dir.mkdir(parents=True, exist_ok=True)
            next_idx = _next_image_index(emp_dir)

        for fname, raw_bytes, img_bgr in decoded_imgs:
            faces, quality, embedding = assess_face_quality_and_embed(img_bgr)
            valid_emb = bool(quality.get("ok") and _is_valid_embedding(embedding))
            saved_filename: Optional[str] = None

            if valid_emb:
                if emp_dir is not None:
                    while True:
                        candidate = emp_dir / f"image_{next_idx:03d}.jpg"
                        next_idx += 1
                        if not candidate.exists():
                            ok_enc, jpg_buf = cv2.imencode(".jpg", img_bgr, [int(cv2.IMWRITE_JPEG_QUALITY), 95])
                            candidate.write_bytes(jpg_buf.tobytes() if ok_enc else raw_bytes)
                            saved_filename = candidate.name
                            break
                valid_embeddings.append(np.array(embedding, dtype=np.float32))

            results.append({
                "filename": fname,
                "saved_filename": saved_filename,
                "faces": faces,
                "quality": quality,
                "has_embedding": valid_emb,
                "embedding": embedding if valid_emb else None,
            })

        mean_embedding: Optional[List[float]] = None
        if valid_embeddings:
            stacked = np.vstack(valid_embeddings)
            mean_vec = np.mean(stacked, axis=0)
            norm = np.linalg.norm(mean_vec)
            if norm > 1e-7:
                mean_vec = mean_vec / norm
            mean_embedding = [round(float(v), 6) for v in mean_vec.tolist()]

        return {
            "results": results,
            "valid_count": len(valid_embeddings),
            "total_count": len(decoded_imgs),
            "mean_embedding": mean_embedding,
        }

    return await run_in_threadpool(_process_batch)


async def _execute_passive_verification(
    frames: List[UploadFile],
    meta: Optional[str],
    timestamps_ms_json: Optional[str],
    expected_staff_id: Optional[str],
    expected_staff_name: Optional[str],
    enrolled_templates_json: Optional[str],
):
    """
    Passive CNN liveness + strict 1:1 employee verification pipeline:
    1. Decode 5-8 camera burst frames
    2. MediaPipe BlazeFace detection & face quality gating
    3. Multi-scale passive MiniFASNet CNN anti-spoofing (LIVE / SPOOF / UNCERTAIN)
    4. Batched FaceNet 512-dim embedding + 1:1 matching strictly for expected_staff_id
    """
    t_req_start = time.perf_counter()
    if len(frames) < 5 or len(frames) > 20:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Sequence must contain between 5 and 20 frames. Received {len(frames)}.",
        )

    timestamps_ms: List[int] = []
    if timestamps_ms_json:
        try:
            parsed_ts = json.loads(timestamps_ms_json)
            if isinstance(parsed_ts, list):
                timestamps_ms = [int(t) for t in parsed_ts]
        except Exception as exc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Invalid JSON in timestamps_ms field: {exc}",
            )
    elif meta:
        try:
            meta_dict = json.loads(meta)
            if isinstance(meta_dict, dict):
                raw_ts = meta_dict.get("timestamps_ms", [])
                if isinstance(raw_ts, list):
                    timestamps_ms = [int(t) for t in raw_ts]
        except Exception as exc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Invalid JSON in meta field: {exc}",
            )

    if len(timestamps_ms) != len(frames):
        timestamps_ms = [i * 120 for i in range(len(frames))]

    enrolled_templates: Optional[List[List[float]]] = None
    if enrolled_templates_json:
        try:
            parsed = json.loads(enrolled_templates_json)
            if isinstance(parsed, list):
                enrolled_templates = parsed
        except Exception:
            enrolled_templates = None

    # Pre-check enrollment before heavy inference when DB templates are absent
    if expected_staff_id and not enrolled_templates and not legacy_api.is_employee_enrolled(expected_staff_id, expected_staff_name):
        return JSONResponse(content={
            "antispoof_status": None,
            "liveness_passed": False,
            "liveness_score": 0.0,
            "checks": {"enrollment": {"passed": False, "value": expected_staff_id, "code": "NOT_ENROLLED"}},
            "antispoof_details": None,
            "neutral_embedding": None,
            "continuity_ok": False,
            "verification_status": "NOT_ENROLLED",
            "match": False,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "timings_ms": {"total_ms": round((time.perf_counter() - t_req_start) * 1000, 1)},
        })

    frames_bgr = []
    for f in frames:
        data = await f.read()
        frames_bgr.append(decode_and_validate_image(data, f.content_type))

    analyzer: Optional[PassiveLivenessAnalyzer] = ml_context.get("liveness_analyzer")
    if analyzer is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Passive liveness analyzer not initialized.",
        )

    def _run_sequence_pipeline():
        with _detector_lock:
            result = analyzer.analyze_sequence(
                frames_bgr=frames_bgr,
                timestamps_ms=timestamps_ms,
            )

        timings = dict(result.get("timings_ms") or {})
        result.setdefault("match", False)
        result.setdefault("confidence", 0.0)
        result.setdefault("similarity_score", 0.0)

        is_live = result.get("antispoof_status") == "LIVE" and bool(result.get("liveness_passed"))
        if is_live and result.get("neutral_embedding") is not None:
            probe_vec = np.array(result["neutral_embedding"], dtype=np.float32)
            if expected_staff_id or expected_staff_name:
                v_res = legacy_api.verify_employee_1to1(
                    probe_embedding=probe_vec,
                    expected_staff_id=expected_staff_id,
                    expected_staff_name=expected_staff_name,
                    enrolled_embeddings=enrolled_templates,
                    confidence_threshold=FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
                    similarity_threshold=FACENET_DEFAULT_SIMILARITY_THRESHOLD,
                )
                result["verification_status"] = v_res["status"]
                result["match"] = v_res["match"]
                result["confidence"] = v_res["confidence"]
                result["similarity_score"] = v_res["similarity_score"]
                result["identity"] = v_res
                timings["matching_ms"] = v_res.get("matching_ms", 0.0)
            elif legacy_api.app_state.get("facenet_svm") is not None:
                try:
                    t_m0 = time.perf_counter()
                    result["identity"] = legacy_api.classify_embedding_vector(
                        probe_vec,
                        model_type="facenet",
                        confidence_threshold=FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
                        similarity_threshold=FACENET_DEFAULT_SIMILARITY_THRESHOLD,
                    )
                    timings["matching_ms"] = round((time.perf_counter() - t_m0) * 1000, 1)
                except Exception as exc:
                    logger.warning("Inline SVM identity classification skipped: %s", exc)
        else:
            # Never pass embeddings or identity match when not strictly LIVE
            result["neutral_embedding"] = None

        timings["total_ms"] = round((time.perf_counter() - t_req_start) * 1000, 1)
        result["timings_ms"] = timings
        return result

    result = await run_in_threadpool(_run_sequence_pipeline)
    return JSONResponse(content=result)


@app.post("/v1/passive-verify", tags=["Liveness"])
async def passive_verify_sequence(
    frames: List[UploadFile] = File(...),
    timestamps_ms: Optional[str] = Form(None),
    meta: Optional[str] = Form(None),
    expected_staff_id: Optional[str] = Form(None),
    expected_staff_name: Optional[str] = Form(None),
    enrolled_templates_json: Optional[str] = Form(None),
):
    """Primary passive CNN anti-spoofing + strict 1:1 FaceNet employee verification endpoint."""
    return await _execute_passive_verification(
        frames=frames,
        meta=meta,
        timestamps_ms_json=timestamps_ms,
        expected_staff_id=expected_staff_id,
        expected_staff_name=expected_staff_name,
        enrolled_templates_json=enrolled_templates_json,
    )


@app.post("/v1/analyze-sequence", tags=["Liveness"])
async def analyze_liveness_sequence(
    frames: List[UploadFile] = File(...),
    meta: Optional[str] = Form(None),
    timestamps_ms: Optional[str] = Form(None),
    expected_staff_id: Optional[str] = Form(None),
    expected_staff_name: Optional[str] = Form(None),
    enrolled_templates_json: Optional[str] = Form(None),
):
    """Backward-compatible passive verification alias (active challenges removed)."""
    return await _execute_passive_verification(
        frames=frames,
        meta=meta,
        timestamps_ms_json=timestamps_ms,
        expected_staff_id=expected_staff_id,
        expected_staff_name=expected_staff_name,
        enrolled_templates_json=enrolled_templates_json,
    )


@app.post("/v1/identify", tags=["Diagnostic 1:N"])
async def legacy_identify(image: UploadFile = File(...)):
    data = await image.read()
    img_bgr = decode_and_validate_image(data, image.content_type)
    result = await run_in_threadpool(
        legacy_api.run_inference_on_image,
        img_bgr,
        model_type="facenet",
        confidence_threshold=FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
        similarity_threshold=FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    )
    return JSONResponse(content=result)


@app.delete("/v1/biometrics/{staff_id}", tags=["Biometrics"])
async def delete_biometrics(staff_id: str):
    clean_id = _validate_employee_code(staff_id)
    emp_dir = (EMPLOYEES_DATASET_DIR / clean_id).resolve()
    base_dir = EMPLOYEES_DATASET_DIR.resolve()
    if base_dir in emp_dir.parents and emp_dir.exists():
        shutil.rmtree(emp_dir, ignore_errors=True)
    result = await run_in_threadpool(legacy_api.delete_employee_biometrics_core, clean_id)
    return JSONResponse(content=result)


app.include_router(legacy_api.biometric_router)


def main():
    import uvicorn
    host = os.environ.get("FACE_SERVICE_HOST", "0.0.0.0" if os.environ.get("PORT") else "127.0.0.1")
    port = int(os.environ.get("PORT", os.environ.get("FACE_SERVICE_PORT", "8001")))
    uvicorn.run("src.service_api:app", host=host, port=port, reload=False)


if __name__ == "__main__":
    main()

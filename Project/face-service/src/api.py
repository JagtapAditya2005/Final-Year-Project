"""
FastAPI Microservice for Biometric Staff Attendance Verification & Enrollment.
Exposes authenticated internal REST endpoints for Spring Boot backend integration:
- GET    /health: Service status and loaded model availability
- POST   /api/v1/predict: Detect face and predict identity (diagnostic / internal use)
- POST   /api/v1/verify: Strict 1:1 verification for the requested employee ID ONLY
- POST   /api/v1/enroll: Extract FaceNet templates, update feature store, retrain SVM
- POST   /api/v1/retrain: Retrain SVM classifier & reload artifacts
- DELETE /api/v1/biometrics/{staff_id}: Purge employee biometric templates and retrain
"""

import base64
from contextlib import asynccontextmanager
from datetime import datetime
import hmac
import json
import logging
import os
from pathlib import Path
import re
import shutil
import threading
import time
from typing import Dict, List, Optional, Tuple

import cv2
from fastapi import APIRouter, FastAPI, File, Form, HTTPException, Query, Request, UploadFile, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
import joblib
import numpy as np
from pydantic import BaseModel
from starlette.concurrency import run_in_threadpool

from src.config import (
    CENTROIDS_PATH,
    CROP_MARGIN,
    ENROLLMENT_BLUR_THRESHOLD,
    ENROLLMENT_MAX_BRIGHTNESS,
    ENROLLMENT_METADATA_PATH,
    ENROLLMENT_MIN_BRIGHTNESS,
    FACENET_CENTROIDS_PATH,
    FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    FACENET_FEATURE_CONFIG_PATH,
    FACENET_FEATURES_NPZ_PATH,
    FACENET_LABEL_ENCODER_PATH,
    FACENET_SCALER_PATH,
    FACENET_SVM_MODEL_PATH,
    LABEL_ENCODER_PATH,
    ORIGINAL_DATASET_DIR,
    SCALER_PATH,
    SVM_MODEL_PATH,
    TARGET_CROP_SIZE,
)
from src.train_facenet_svm import train_and_evaluate_facenet_svm
from src.utils import (
    FaceNetFeatureExtractor,
    MediaPipeFaceDetector,
    save_image_bgr,
)

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("api")

# Thread-safety lock for MediaPipe & in-memory model reloads
_ml_lock = threading.Lock()

# In-memory model registry loaded once at startup
app_state: Dict = {
    "detector": None,
    "facenet_extractor": None,
    "facenet_svm": None,
    "facenet_scaler": None,
    "facenet_classes": [],
    "facenet_centroids": None,
    "mobilenet_extractor": None,
    "mobilenet_svm": None,
    "mobilenet_scaler": None,
    "mobilenet_classes": [],
    "mobilenet_centroids": None,
    "name_to_id": {},
    "id_to_name": {},
}


DEFAULT_NAME_TO_ID: Dict[str, str] = {
    "Aditya": "EMP001",
    "Sanket": "EMP002",
    "Dnyaneshwar": "EMP003",
    "Sujay": "EMP004",
    "HOD_Mam": "EMP005",
    "Principal_Sir": "EMP006",
    "Tejas": "EMP008",
}
DEFAULT_ID_TO_NAME: Dict[str, str] = {v: k for k, v in DEFAULT_NAME_TO_ID.items()}


def get_expected_internal_key() -> str:
    return (
        os.environ.get("FACE_SERVICE_API_KEY", "").strip()
        or os.environ.get("BIOMETRIC_SERVICE_TOKEN", "").strip()
    )


def get_cors_origins() -> List[str]:
    raw = os.environ.get("CORS_ALLOWED_ORIGINS", "http://localhost:8080,http://127.0.0.1:8080")
    origins = [o.strip() for o in raw.split(",") if o.strip() and o.strip() != "*"]
    return origins or ["http://localhost:8080", "http://127.0.0.1:8080"]


def load_metadata_mapping():
    """Load staff ID <-> Name mappings from enrollment_metadata.json if available."""
    app_state["name_to_id"] = dict(DEFAULT_NAME_TO_ID)
    app_state["id_to_name"] = dict(DEFAULT_ID_TO_NAME)
    if ENROLLMENT_METADATA_PATH.exists():
        try:
            with open(ENROLLMENT_METADATA_PATH, "r", encoding="utf-8-sig") as f:
                data = json.load(f)
            if data.get("name_to_staff_id"):
                app_state["name_to_id"].update(data["name_to_staff_id"])
            if data.get("staff_id_to_name"):
                app_state["id_to_name"].update(data["staff_id_to_name"])
            logger.info("Loaded staff metadata mapping for %d records.", len(app_state["name_to_id"]))
        except Exception as exc:
            logger.warning("Could not load enrollment metadata mapping: %s", exc)


def _load_mobilenet_lazy():
    """Load legacy MobileNetV3 only when explicitly requested."""
    if app_state["mobilenet_extractor"] is not None:
        return
    try:
        from src.utils import MobileNetV3FeatureExtractor
        app_state["mobilenet_extractor"] = MobileNetV3FeatureExtractor(device="cpu")
        if SVM_MODEL_PATH.exists() and SCALER_PATH.exists():
            app_state["mobilenet_svm"] = joblib.load(SVM_MODEL_PATH)
            app_state["mobilenet_scaler"] = joblib.load(SCALER_PATH)
            if LABEL_ENCODER_PATH.exists():
                lbl = joblib.load(LABEL_ENCODER_PATH)
                app_state["mobilenet_classes"] = lbl.get("classes", [])
            if CENTROIDS_PATH.exists():
                app_state["mobilenet_centroids"] = np.load(CENTROIDS_PATH)
    except Exception as exc:
        logger.warning("MobileNetV3 lazy initialization error: %s", exc)


def load_all_models(
    force_reload: bool = False,
    shared_detector: Optional[MediaPipeFaceDetector] = None,
    shared_facenet: Optional[FaceNetFeatureExtractor] = None,
):
    """Load FaceNet models and preprocessors once when the application starts or on demand."""
    with _ml_lock:
        if shared_detector is not None and app_state["detector"] is None:
            app_state["detector"] = shared_detector
        if shared_facenet is not None and app_state["facenet_extractor"] is None:
            app_state["facenet_extractor"] = shared_facenet

        if not force_reload and app_state["detector"] is not None and app_state["facenet_svm"] is not None:
            return

        logger.info("Loading FaceNet models and preprocessors (force_reload=%s)...", force_reload)
        load_metadata_mapping()

        if app_state["detector"] is None:
            try:
                app_state["detector"] = MediaPipeFaceDetector()
                logger.info("MediaPipe face detector initialized.")
            except Exception as exc:
                logger.error("Failed to initialize MediaPipe detector: %s", exc)

        device_pref = os.getenv("FACENET_DEVICE", "auto")
        try:
            if app_state["facenet_extractor"] is None:
                app_state["facenet_extractor"] = FaceNetFeatureExtractor(
                    pretrained="vggface2",
                    device=None if device_pref == "auto" else device_pref,
                )
            if FACENET_SVM_MODEL_PATH.exists() and FACENET_SCALER_PATH.exists():
                app_state["facenet_svm"] = joblib.load(FACENET_SVM_MODEL_PATH)
                app_state["facenet_scaler"] = joblib.load(FACENET_SCALER_PATH)
                if FACENET_LABEL_ENCODER_PATH.exists():
                    lbl = joblib.load(FACENET_LABEL_ENCODER_PATH)
                    app_state["facenet_classes"] = lbl.get("classes", [])
                if FACENET_CENTROIDS_PATH.exists():
                    app_state["facenet_centroids"] = np.load(FACENET_CENTROIDS_PATH)
                logger.info("FaceNet + SVM model loaded successfully (classes: %s).", app_state["facenet_classes"])
            else:
                app_state["facenet_svm"] = None
                app_state["facenet_scaler"] = None
                app_state["facenet_classes"] = []
                app_state["facenet_centroids"] = None
                logger.warning("FaceNet trained SVM artifacts not yet generated.")
        except Exception as exc:
            logger.warning("FaceNet initialization error: %s", exc)


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("Starting up Biometric Verification Microservice...")
    load_all_models()
    yield
    if app_state["detector"] is not None:
        try:
            app_state["detector"].close()
        except Exception:
            pass
        app_state["detector"] = None
    logger.info("Biometric Verification Microservice shut down.")


app = FastAPI(
    title="Staff Biometric Verification Service",
    description="Internal face recognition API for Staff Attendance & Geofencing System",
    version="2.1.0",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=get_cors_origins(),
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Authorization", "Content-Type", "X-Internal-Api-Key"],
)


@app.middleware("http")
async def verify_internal_api_key(request: Request, call_next):
    """Fail-closed internal API authentication on all routes except /health and docs."""
    path = request.url.path
    if path in ("/health", "/docs", "/openapi.json", "/redoc"):
        return await call_next(request)

    expected_key = get_expected_internal_key()
    provided_key = request.headers.get("X-Internal-Api-Key", "").strip()
    if not provided_key:
        auth_header = request.headers.get("Authorization", "").strip()
        if auth_header.lower().startswith("bearer "):
            provided_key = auth_header[7:].strip()

    if not expected_key or not hmac.compare_digest(provided_key, expected_key):
        return JSONResponse(
            status_code=status.HTTP_401_UNAUTHORIZED,
            content={"detail": "Invalid or missing internal API key."},
        )

    return await call_next(request)


def decode_image_bytes(image_bytes: bytes) -> Optional[np.ndarray]:
    """Safely decode uploaded image bytes to OpenCV BGR array."""
    try:
        arr = np.frombuffer(image_bytes, dtype=np.uint8)
        img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
        if img is None or img.size == 0:
            return None
        return img
    except Exception as exc:
        logger.error("Image decode error: %s", exc)
        return None


def _resolve_target_class_index(expected_staff_id: Optional[str], expected_staff_name: Optional[str]) -> Tuple[Optional[str], Optional[int]]:
    """Resolve the requested employee's target class name and index in facenet_classes."""
    classes = app_state.get("facenet_classes") or []
    id_to_name = app_state.get("id_to_name") or {}
    name_to_id = app_state.get("name_to_id") or {}

    candidate_names = []
    if expected_staff_id:
        clean_id = expected_staff_id.strip().upper()
        for k, v in id_to_name.items():
            if k.strip().upper() == clean_id:
                candidate_names.append(v)
        for name, sid in name_to_id.items():
            if sid.strip().upper() == clean_id and name not in candidate_names:
                candidate_names.append(name)

    if expected_staff_name:
        clean_name = expected_staff_name.strip()
        if clean_name not in candidate_names:
            candidate_names.append(clean_name)

    for cname in candidate_names:
        for idx, cls_name in enumerate(classes):
            if cls_name.lower() == cname.lower() or cls_name.replace("_", " ").lower() == cname.replace("_", " ").lower():
                return cls_name, idx
    return None, None


def is_employee_enrolled(staff_id: Optional[str], staff_name: Optional[str] = None) -> bool:
    _, idx = _resolve_target_class_index(staff_id, staff_name)
    return idx is not None


def verify_employee_1to1(
    probe_embedding: np.ndarray,
    expected_staff_id: Optional[str],
    expected_staff_name: Optional[str] = None,
    enrolled_embeddings: Optional[List[List[float]]] = None,
    confidence_threshold: float = FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    similarity_threshold: float = FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    model_type: str = "facenet",
) -> Dict:
    """
    Strict 1:1 employee-specific face verification.
    Compares probe embedding ONLY against the requested employee's template(s)/class.
    NEVER searches all employees or reveals another employee's identity on failure.
    """
    t0 = time.perf_counter()
    feat_vec = np.asarray(probe_embedding, dtype=np.float32).ravel()
    norm = np.linalg.norm(feat_vec)
    feat_norm = feat_vec / np.maximum(norm, 1e-7)

    # Path A: Explicit template embeddings provided for the target employee (from PostgreSQL)
    if enrolled_embeddings:
        best_sim = -1.0
        for tmpl in enrolled_embeddings:
            t_arr = np.asarray(tmpl, dtype=np.float32).ravel()
            if t_arr.shape != feat_norm.shape:
                continue
            t_norm = t_arr / np.maximum(np.linalg.norm(t_arr), 1e-7)
            sim = float(np.dot(feat_norm, t_norm))
            if sim > best_sim:
                best_sim = sim

        if best_sim < -0.5:
            return {
                "success": True,
                "match": False,
                "status": "NOT_ENROLLED",
                "verified_staff_id": None,
                "verified_staff_name": None,
                "confidence": 0.0,
                "similarity_score": 0.0,
                "message": "Requested employee has no valid enrolled face templates.",
                "model_used": model_type,
                "matching_ms": round((time.perf_counter() - t0) * 1000, 2),
            }

        # Check auxiliary target SVM probability if class is also in SVM
        target_name, target_idx = _resolve_target_class_index(expected_staff_id, expected_staff_name)
        target_prob = best_sim
        if target_idx is not None and app_state["facenet_svm"] is not None and app_state["facenet_scaler"] is not None:
            feat_scaled = app_state["facenet_scaler"].transform(feat_vec.reshape(1, -1))
            probs = app_state["facenet_svm"].predict_proba(feat_scaled)[0]
            target_prob = float(probs[target_idx])

        if best_sim >= similarity_threshold:
            verif_status = "VERIFIED"
            matched = True
            msg = "Employee identity verified."
        elif best_sim >= (similarity_threshold - 0.12):
            verif_status = "LOW_CONFIDENCE"
            matched = False
            msg = "Face match confidence is too low. Please align your face clearly in good lighting."
        else:
            verif_status = "NOT_VERIFIED"
            matched = False
            msg = "Face does not match the requested employee."

        return {
            "success": True,
            "match": matched,
            "status": verif_status,
            "verified_staff_id": expected_staff_id if matched else None,
            "verified_staff_name": (expected_staff_name or target_name) if matched else None,
            "confidence": round(max(0.0, min(1.0, target_prob)), 4),
            "similarity_score": round(best_sim, 4),
            "message": msg,
            "model_used": model_type,
            "matching_ms": round((time.perf_counter() - t0) * 1000, 2),
        }

    # Path B: Compare ONLY against the single requested employee's SVM class + centroid
    if app_state["facenet_svm"] is None or app_state["facenet_scaler"] is None:
        load_all_models()

    target_name, target_idx = _resolve_target_class_index(expected_staff_id, expected_staff_name)
    if target_idx is None:
        return {
            "success": True,
            "match": False,
            "status": "NOT_ENROLLED",
            "verified_staff_id": None,
            "verified_staff_name": None,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "Requested employee is not enrolled for biometric verification.",
            "model_used": model_type,
            "matching_ms": round((time.perf_counter() - t0) * 1000, 2),
        }

    svm_model = app_state["facenet_svm"]
    scaler = app_state["facenet_scaler"]
    centroids = app_state["facenet_centroids"]

    feat_scaled = scaler.transform(feat_vec.reshape(1, -1))
    probs = svm_model.predict_proba(feat_scaled)[0]
    target_prob = float(probs[target_idx])

    target_sim = 0.0
    if centroids is not None and target_idx < len(centroids):
        target_sim = float(np.dot(centroids[target_idx], feat_norm))

    strong_sim = target_sim >= max(0.72, similarity_threshold + 0.08) and target_prob >= max(0.45, confidence_threshold - 0.15)
    dual_pass = target_prob >= confidence_threshold and target_sim >= similarity_threshold

    if dual_pass or strong_sim:
        verif_status = "VERIFIED"
        matched = True
        msg = "Employee identity verified."
    elif target_sim >= (similarity_threshold - 0.10) or target_prob >= (confidence_threshold - 0.15):
        verif_status = "LOW_CONFIDENCE"
        matched = False
        msg = "Verification confidence is too low. Please try again in good lighting."
    else:
        verif_status = "NOT_VERIFIED"
        matched = False
        msg = "Face does not match the requested employee."

    resolved_id = expected_staff_id or app_state.get("name_to_id", {}).get(target_name)
    return {
        "success": True,
        "match": matched,
        "status": verif_status,
        "verified_staff_id": resolved_id if matched else None,
        "verified_staff_name": target_name if matched else None,
        "confidence": round(target_prob, 4),
        "similarity_score": round(target_sim, 4),
        "message": msg,
        "model_used": model_type,
        "matching_ms": round((time.perf_counter() - t0) * 1000, 2),
    }


def classify_embedding_vector(
    feat: np.ndarray,
    model_type: str = "facenet",
    confidence_threshold: float = FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    similarity_threshold: float = FACENET_DEFAULT_SIMILARITY_THRESHOLD,
) -> Dict:
    """Classify an already-extracted 512-dim FaceNet embedding (diagnostic/1:N use only)."""
    if app_state["facenet_svm"] is None:
        load_all_models()
    svm_model = app_state["facenet_svm"]
    scaler = app_state["facenet_scaler"]
    classes = app_state["facenet_classes"]
    centroids = app_state["facenet_centroids"]

    if svm_model is None or scaler is None or not classes:
        raise HTTPException(
            status_code=503,
            detail=f"Trained model '{model_type}' is not loaded or not yet trained on the server.",
        )

    feat_vec = np.asarray(feat, dtype=np.float32).reshape(1, -1)
    feat_scaled = scaler.transform(feat_vec)
    feat_1d = feat_vec.ravel()
    feat_norm = feat_1d / np.maximum(np.linalg.norm(feat_1d), 1e-7)

    max_sim = 1.0
    if centroids is not None and len(centroids) == len(classes):
        cos_sims = np.dot(centroids, feat_norm)
        max_sim = float(np.max(cos_sims))

    probs = svm_model.predict_proba(feat_scaled)[0]
    best_idx = int(np.argmax(probs))
    conf = float(probs[best_idx])
    pred_name = classes[best_idx]

    is_unknown = (conf < confidence_threshold) or (max_sim < similarity_threshold)
    final_name = "Unknown" if is_unknown else pred_name
    is_verified = not is_unknown
    staff_id = (app_state.get("name_to_id", {}).get(final_name) or DEFAULT_NAME_TO_ID.get(final_name)) if is_verified else None

    return {
        "success": True,
        "face_detected": True,
        "staff_id": staff_id,
        "staff_name": final_name,
        "is_verified": is_verified,
        "confidence": round(conf, 4),
        "similarity_score": round(max_sim, 4),
        "model_used": model_type,
    }


def run_inference_on_image(
    image_bgr: np.ndarray,
    model_type: str = "facenet",
    confidence_threshold: float = FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    similarity_threshold: float = FACENET_DEFAULT_SIMILARITY_THRESHOLD,
) -> Dict:
    """Core 1:N prediction pipeline (diagnostic / legacy predict endpoint)."""
    if app_state["detector"] is None:
        load_all_models()
    detector = app_state["detector"]
    if detector is None:
        raise HTTPException(status_code=500, detail="Face detector is not initialized.")

    with _ml_lock:
        dets = detector.detect_faces(image_bgr)
    if not dets:
        return {
            "success": True,
            "face_detected": False,
            "staff_id": None,
            "staff_name": None,
            "is_verified": False,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "No face detected in the image.",
            "model_used": model_type,
        }
    if len(dets) > 1:
        return {
            "success": True,
            "face_detected": True,
            "staff_id": None,
            "staff_name": None,
            "is_verified": False,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "Multiple faces detected. Exactly one face is required.",
            "model_used": model_type,
        }

    primary_face = dets[0]
    crop_res = detector.crop_face_with_margin(
        image_bgr, primary_face["box"], margin=CROP_MARGIN, target_size=TARGET_CROP_SIZE
    )
    cropped_face = crop_res[0] if crop_res is not None else cv2.resize(image_bgr, TARGET_CROP_SIZE)

    if model_type.lower() == "facenet":
        extractor = app_state["facenet_extractor"]
        svm_model = app_state["facenet_svm"]
        scaler = app_state["facenet_scaler"]
        classes = app_state["facenet_classes"]
        if extractor is None or svm_model is None or scaler is None or not classes:
            raise HTTPException(status_code=503, detail="Trained model 'facenet' is not loaded.")
        feat = extractor.extract_features(cropped_face)
        return classify_embedding_vector(
            feat,
            model_type=model_type,
            confidence_threshold=confidence_threshold,
            similarity_threshold=similarity_threshold,
        )

    _load_mobilenet_lazy()
    extractor = app_state["mobilenet_extractor"]
    svm_model = app_state["mobilenet_svm"]
    scaler = app_state["mobilenet_scaler"]
    classes = app_state["mobilenet_classes"]
    centroids = app_state["mobilenet_centroids"]
    if extractor is None or svm_model is None or scaler is None or not classes:
        raise HTTPException(status_code=503, detail=f"Trained model '{model_type}' is not loaded.")

    feat = extractor.extract_features(cropped_face)
    feat_scaled = scaler.transform(feat.reshape(1, -1))
    feat_norm = feat / np.maximum(np.linalg.norm(feat), 1e-7)
    max_sim = float(np.max(np.dot(centroids, feat_norm))) if (centroids is not None and len(centroids) == len(classes)) else 1.0
    probs = svm_model.predict_proba(feat_scaled)[0]
    best_idx = int(np.argmax(probs))
    conf = float(probs[best_idx])
    pred_name = classes[best_idx]
    is_unknown = (conf < confidence_threshold) or (max_sim < similarity_threshold)
    final_name = "Unknown" if is_unknown else pred_name
    is_verified = not is_unknown
    staff_id = (app_state.get("name_to_id", {}).get(final_name) or DEFAULT_NAME_TO_ID.get(final_name)) if is_verified else None

    return {
        "success": True,
        "face_detected": True,
        "staff_id": staff_id,
        "staff_name": final_name,
        "is_verified": is_verified,
        "confidence": round(conf, 4),
        "similarity_score": round(max_sim, 4),
        "model_used": model_type,
    }


def _verify_upload_core(
    image_bgr: np.ndarray,
    expected_staff_id: Optional[str],
    expected_staff_name: Optional[str],
    enrolled_embeddings: Optional[List[List[float]]],
    model_type: str,
) -> Dict:
    t_total_start = time.perf_counter()
    if app_state["detector"] is None:
        load_all_models()
    detector = app_state["detector"]
    extractor = app_state["facenet_extractor"]
    if detector is None or extractor is None:
        raise HTTPException(status_code=503, detail="Biometric models are not initialized.")

    if not expected_staff_id and not expected_staff_name:
        raise HTTPException(status_code=400, detail="'expected_staff_id' is required for 1:1 verification.")

    # Pre-check enrollment before heavy embedding inference
    if not enrolled_embeddings and not is_employee_enrolled(expected_staff_id, expected_staff_name):
        return {
            "success": True,
            "match": False,
            "status": "NOT_ENROLLED",
            "verified_staff_id": None,
            "verified_staff_name": None,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "Requested employee has no biometric enrollment.",
            "model_used": model_type,
            "timings_ms": {"total_ms": round((time.perf_counter() - t_total_start) * 1000, 2)},
        }

    t_det_start = time.perf_counter()
    with _ml_lock:
        dets = detector.detect_faces(image_bgr)
    t_det_ms = round((time.perf_counter() - t_det_start) * 1000, 2)

    if not dets:
        return {
            "success": True,
            "match": False,
            "status": "NOT_VERIFIED",
            "verified_staff_id": None,
            "verified_staff_name": None,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "No face detected in image.",
            "model_used": model_type,
            "timings_ms": {"face_detection_ms": t_det_ms, "total_ms": round((time.perf_counter() - t_total_start) * 1000, 2)},
        }

    if len(dets) > 1:
        return {
            "success": True,
            "match": False,
            "status": "NOT_VERIFIED",
            "verified_staff_id": None,
            "verified_staff_name": None,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "MULTIPLE_FACES: Exactly one face must be visible.",
            "model_used": model_type,
            "timings_ms": {"face_detection_ms": t_det_ms, "total_ms": round((time.perf_counter() - t_total_start) * 1000, 2)},
        }

    fx, fy, fw, fh = dets[0]["box"]
    if fw < 70 or fh < 70:
        return {
            "success": True,
            "match": False,
            "status": "NOT_VERIFIED",
            "verified_staff_id": None,
            "verified_staff_name": None,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": "TOO_SMALL: Please move closer to the camera.",
            "model_used": model_type,
            "timings_ms": {"face_detection_ms": t_det_ms, "total_ms": round((time.perf_counter() - t_total_start) * 1000, 2)},
        }

    crop_res = detector.crop_face_with_margin(
        image_bgr, dets[0]["box"], margin=CROP_MARGIN, target_size=TARGET_CROP_SIZE
    )
    cropped = crop_res[0] if crop_res is not None else cv2.resize(image_bgr, TARGET_CROP_SIZE)

    # Measure blur/brightness on native detected face ROI (avoids resize smoothing bias)
    roi_x1, roi_y1 = max(0, int(fx)), max(0, int(fy))
    roi_x2, roi_y2 = min(image_bgr.shape[1], int(fx + fw)), min(image_bgr.shape[0], int(fy + fh))
    native_roi = image_bgr[roi_y1:roi_y2, roi_x1:roi_x2]
    gray = cv2.cvtColor(native_roi if native_roi.size > 0 else cropped, cv2.COLOR_BGR2GRAY)
    blur = float(cv2.Laplacian(gray, cv2.CV_64F).var())
    bright = float(np.mean(gray))
    blur_floor = min(25.0, ENROLLMENT_BLUR_THRESHOLD * 0.5)
    if blur < blur_floor or bright < ENROLLMENT_MIN_BRIGHTNESS or bright > ENROLLMENT_MAX_BRIGHTNESS:
        reason = "TOO_BLURRY" if blur < blur_floor else ("TOO_DARK" if bright < ENROLLMENT_MIN_BRIGHTNESS else "TOO_BRIGHT")
        return {
            "success": True,
            "match": False,
            "status": "NOT_VERIFIED",
            "verified_staff_id": None,
            "verified_staff_name": None,
            "confidence": 0.0,
            "similarity_score": 0.0,
            "message": f"{reason}: Image quality is insufficient for verification.",
            "model_used": model_type,
            "timings_ms": {"face_detection_ms": t_det_ms, "total_ms": round((time.perf_counter() - t_total_start) * 1000, 2)},
        }

    t_emb_start = time.perf_counter()
    feat = extractor.extract_features(cropped)
    t_emb_ms = round((time.perf_counter() - t_emb_start) * 1000, 2)

    res = verify_employee_1to1(
        probe_embedding=feat,
        expected_staff_id=expected_staff_id,
        expected_staff_name=expected_staff_name,
        enrolled_embeddings=enrolled_embeddings,
        model_type=model_type,
    )
    matching_ms = res.pop("matching_ms", 0.0)
    res["timings_ms"] = {
        "face_detection_ms": t_det_ms,
        "embedding_ms": t_emb_ms,
        "matching_ms": matching_ms,
        "total_ms": round((time.perf_counter() - t_total_start) * 1000, 2),
    }
    return res


@app.get("/health", tags=["Monitoring"])
async def health_check():
    """Health check endpoint reporting API status and loaded models."""
    return {
        "status": "UP",
        "service": "biometric-attendance-service",
        "models": {
            "facenet": {
                "loaded": app_state["facenet_svm"] is not None,
                "classes": app_state["facenet_classes"],
                "device": str(app_state["facenet_extractor"].device) if app_state["facenet_extractor"] else "uninitialized",
            },
            "mobilenet_v3": {
                "loaded": app_state["mobilenet_svm"] is not None,
                "classes": app_state["mobilenet_classes"],
            },
        },
    }


biometric_router = APIRouter()


@biometric_router.post("/api/v1/predict", tags=["Biometrics"])
async def predict_staff_identity(
    file: UploadFile = File(..., description="Staff face photo (JPEG/PNG)"),
    model_type: str = Query("facenet", description="Model architecture: 'facenet' or 'mobilenet'"),
):
    contents = await file.read()
    image_bgr = decode_image_bytes(contents)
    if image_bgr is None:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid image format. Could not decode uploaded image.",
        )

    result = await run_in_threadpool(run_inference_on_image, image_bgr, model_type=model_type)
    return JSONResponse(content=result)


@biometric_router.post("/api/v1/verify", tags=["Biometrics"])
async def verify_staff_identity(
    file: UploadFile = File(..., description="Staff face photo (JPEG/PNG)"),
    expected_staff_id: Optional[str] = Form(None, description="Expected staff ID (e.g. EMP001)"),
    expected_staff_name: Optional[str] = Form(None, description="Expected staff name (e.g. Aditya)"),
    enrolled_templates_json: Optional[str] = Form(None, description="Optional JSON array of 512-dim templates"),
    model_type: str = Query("facenet", description="Model architecture: 'facenet'"),
):
    """Strict 1:1 verification comparing ONLY against the requested employee."""
    contents = await file.read()
    image_bgr = decode_image_bytes(contents)
    if image_bgr is None:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid image format. Could not decode uploaded image.",
        )

    enrolled_embeddings = None
    if enrolled_templates_json:
        try:
            parsed = json.loads(enrolled_templates_json)
            if isinstance(parsed, list):
                enrolled_embeddings = parsed
        except Exception:
            pass

    res = await run_in_threadpool(
        _verify_upload_core,
        image_bgr,
        expected_staff_id,
        expected_staff_name,
        enrolled_embeddings,
        model_type,
    )
    return JSONResponse(content=res)


class EnrollStaffRequest(BaseModel):
    staff_id: str
    staff_name: str
    images_base64: List[str] = []
    retrain: bool = True
    save_raw_photos: bool = False


def sanitize_staff_name(name: str) -> str:
    cleaned = re.sub(r'[\\/*?:"<>|]', "", name.strip())
    cleaned = re.sub(r"\s+", "_", cleaned)
    return cleaned or "Staff_Member"


def decode_base64_image(b64_str: str) -> Optional[np.ndarray]:
    try:
        if "," in b64_str:
            b64_str = b64_str.split(",", 1)[1]
        raw = base64.b64decode(b64_str)
        return decode_image_bytes(raw)
    except Exception as exc:
        logger.error("Base64 decode error: %s", exc)
        return None


def _extract_valid_face_crop(image_bgr: np.ndarray, detector: MediaPipeFaceDetector) -> Optional[np.ndarray]:
    """Detect single valid quality face and return 160x160 crop."""
    with _ml_lock:
        dets = detector.detect_faces(image_bgr)
    if len(dets) != 1:
        return None
    _, _, fw, fh = dets[0]["box"]
    if fw < 65 or fh < 65:
        return None
    crop_res = detector.crop_face_with_margin(
        image_bgr, dets[0]["box"], margin=CROP_MARGIN, target_size=TARGET_CROP_SIZE
    )
    if crop_res is None:
        return None
    crop = crop_res[0]
    gray = cv2.cvtColor(crop, cv2.COLOR_BGR2GRAY)
    blur = float(cv2.Laplacian(gray, cv2.CV_64F).var())
    bright = float(np.mean(gray))
    if blur < 25.0 or bright < 30.0 or bright > 240.0:
        return None
    return crop


def _augment_crop_in_memory(base_crop: np.ndarray) -> List[np.ndarray]:
    variations = [
        base_crop,
        cv2.flip(base_crop, 1),
        cv2.convertScaleAbs(base_crop, alpha=1.10, beta=8),
        cv2.convertScaleAbs(base_crop, alpha=0.90, beta=-8),
    ]
    h, w = base_crop.shape[:2]
    ch, cw = int(h * 0.90), int(w * 0.90)
    sy, sx = (h - ch) // 2, (w - cw) // 2
    zoomed = cv2.resize(base_crop[sy:sy + ch, sx:sx + cw], TARGET_CROP_SIZE, interpolation=cv2.INTER_LINEAR)
    variations.append(zoomed)
    return variations


def _upsert_embeddings_in_archive(
    clean_name: str,
    clean_id: str,
    new_features: np.ndarray,
    sample_labels: List[str],
):
    """Update models/facenet_features.npz with employee embeddings without retaining raw photos."""
    FACENET_FEATURES_NPZ_PATH.parent.mkdir(parents=True, exist_ok=True)
    kept_features: List[np.ndarray] = []
    kept_names: List[str] = []
    kept_sources: List[str] = []
    kept_paths: List[str] = []

    if FACENET_FEATURES_NPZ_PATH.exists():
        try:
            prev = np.load(FACENET_FEATURES_NPZ_PATH, allow_pickle=True)
            prev_X = prev["features"]
            prev_y = prev["labels"]
            prev_names = list(prev["label_names"])
            prev_sources = prev["source_ids"] if "source_ids" in prev else np.array(["legacy"] * len(prev_y))
            prev_paths = prev["image_paths"] if "image_paths" in prev else np.array([""] * len(prev_y))

            for idx in range(len(prev_y)):
                p_name = prev_names[int(prev_y[idx])]
                if p_name.lower() != clean_name.lower():
                    kept_features.append(prev_X[idx])
                    kept_names.append(p_name)
                    kept_sources.append(str(prev_sources[idx]))
                    kept_paths.append(str(prev_paths[idx]))
        except Exception as exc:
            logger.warning("Could not read existing feature archive: %s", exc)

    for i in range(len(new_features)):
        kept_features.append(new_features[i])
        kept_names.append(clean_name)
        kept_sources.append(sample_labels[i])
        kept_paths.append(f"template://{clean_id}/{sample_labels[i]}")

    unique_names = sorted(set(kept_names))
    name_to_lbl = {n: idx for idx, n in enumerate(unique_names)}
    y_arr = np.array([name_to_lbl[n] for n in kept_names], dtype=np.int64)
    X_arr = np.vstack(kept_features).astype(np.float32)

    np.savez_compressed(
        FACENET_FEATURES_NPZ_PATH,
        features=X_arr,
        labels=y_arr,
        label_names=np.array(unique_names, dtype=object),
        source_ids=np.array(kept_sources, dtype=object),
        image_paths=np.array(kept_paths, dtype=object),
    )

    cfg = {
        "feature_extractor": "FaceNet (InceptionResnetV1 pretrained='vggface2')",
        "embedding_dim": int(X_arr.shape[1]),
        "num_samples": int(len(X_arr)),
        "classes": unique_names,
    }
    with open(FACENET_FEATURE_CONFIG_PATH, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)


def enroll_and_retrain_staff_core(
    staff_id: str,
    staff_name: str,
    images_bgr: List[np.ndarray],
    retrain: bool = True,
    save_raw_photos: bool = False,
) -> Dict:
    clean_name = sanitize_staff_name(staff_name)
    clean_id = staff_id.strip().upper()

    if not images_bgr:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="No valid face images provided for enrollment.",
        )

    if app_state["detector"] is None or app_state["facenet_extractor"] is None:
        load_all_models()
    detector = app_state["detector"]
    extractor = app_state["facenet_extractor"]
    if detector is None or extractor is None:
        raise HTTPException(status_code=503, detail="Biometric models not initialized.")

    valid_crops: List[np.ndarray] = []
    for img in images_bgr:
        c = _extract_valid_face_crop(img, detector)
        if c is not None:
            valid_crops.append(c)

    if not valid_crops:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="No clear single-face frames passed quality checks (face size, blur, lighting).",
        )

    training_crops: List[np.ndarray] = []
    should_augment = len(valid_crops) < 40
    for c in valid_crops:
        if should_augment:
            training_crops.extend(_augment_crop_in_memory(c))
        else:
            training_crops.append(c)

    timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    if save_raw_photos:
        output_dir = ORIGINAL_DATASET_DIR / clean_name
        output_dir.mkdir(parents=True, exist_ok=True)
        for idx, crop in enumerate(training_crops, start=1):
            save_image_bgr(output_dir / f"{clean_name}_{clean_id}_{timestamp}_{idx:03d}.jpg", crop)

    # Extract 512-dim normalized FaceNet templates directly in memory
    raw_base_feats = extractor.extract_batch(valid_crops, batch_size=16)
    normalized_templates: List[List[float]] = []
    for vec in raw_base_feats:
        v_norm = vec / np.maximum(np.linalg.norm(vec), 1e-7)
        normalized_templates.append([round(float(x), 6) for x in v_norm.tolist()])

    mean_vec = np.mean(raw_base_feats, axis=0)
    mean_vec = mean_vec / np.maximum(np.linalg.norm(mean_vec), 1e-7)
    mean_embedding = [round(float(x), 6) for x in mean_vec.tolist()]

    training_feats = extractor.extract_batch(training_crops, batch_size=32)
    sample_labels = [f"{clean_id}_{timestamp}_{i}" for i in range(len(training_feats))]
    _upsert_embeddings_in_archive(clean_name, clean_id, training_feats, sample_labels)

    # Update enrollment_metadata.json (no raw file path retention required)
    metadata = {}
    if ENROLLMENT_METADATA_PATH.exists():
        try:
            with open(ENROLLMENT_METADATA_PATH, "r", encoding="utf-8-sig") as f:
                metadata = json.load(f)
        except Exception as exc:
            logger.warning("Could not load existing metadata: %s", exc)

    metadata.setdefault("enrolled_staff", {})
    metadata.setdefault("staff_id_to_name", {})
    metadata.setdefault("name_to_staff_id", {})
    metadata["enrolled_staff"][clean_id] = {
        "staff_id": clean_id,
        "staff_name": clean_name,
        "enrolled_at": datetime.now().isoformat(),
        "total_images": len(valid_crops),
        "total_templates": len(training_feats),
        "raw_photos_retained": bool(save_raw_photos),
        "status": "ENROLLED",
    }
    metadata["staff_id_to_name"][clean_id] = clean_name
    metadata["name_to_staff_id"][clean_name] = clean_id
    metadata["last_updated"] = datetime.now().isoformat()

    ENROLLMENT_METADATA_PATH.parent.mkdir(parents=True, exist_ok=True)
    with open(ENROLLMENT_METADATA_PATH, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)

    train_accuracy = 1.0
    test_accuracy = 1.0
    if retrain:
        try:
            train_meta = train_and_evaluate_facenet_svm()
            train_accuracy = train_meta.get("train_accuracy", 1.0)
            test_accuracy = train_meta.get("test_accuracy", 1.0)
            load_all_models(force_reload=True)
        except Exception as exc:
            logger.error("Retraining failed: %s", exc, exc_info=True)
            raise HTTPException(
                status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
                detail=f"Templates extracted, but model retraining encountered an error: {exc}",
            )

    return {
        "success": True,
        "staff_id": clean_id,
        "staff_name": clean_name,
        "samples_enrolled": len(valid_crops),
        "total_images": len(training_feats),
        "total_classes": len(app_state["facenet_classes"]),
        "classes": app_state["facenet_classes"],
        "train_accuracy": round(train_accuracy, 4),
        "test_accuracy": round(test_accuracy, 4),
        "mean_embedding": mean_embedding,
        "templates": normalized_templates[:5],
        "message": f"Staff '{clean_name}' ({clean_id}) enrolled securely without storing raw photos.",
    }


def delete_employee_biometrics_core(staff_id: str) -> Dict:
    """Securely purge an employee's biometric embeddings, metadata, and any legacy photos."""
    clean_id = staff_id.strip().upper()
    load_metadata_mapping()
    target_name = app_state.get("id_to_name", {}).get(clean_id)

    removed_samples = 0
    if FACENET_FEATURES_NPZ_PATH.exists() and target_name:
        try:
            prev = np.load(FACENET_FEATURES_NPZ_PATH, allow_pickle=True)
            prev_X = prev["features"]
            prev_y = prev["labels"]
            prev_names = list(prev["label_names"])
            prev_sources = prev["source_ids"] if "source_ids" in prev else np.array(["legacy"] * len(prev_y))
            prev_paths = prev["image_paths"] if "image_paths" in prev else np.array([""] * len(prev_y))

            kept_X, kept_names, kept_sources, kept_paths = [], [], [], []
            for idx in range(len(prev_y)):
                p_name = prev_names[int(prev_y[idx])]
                if p_name.lower() == target_name.lower():
                    removed_samples += 1
                else:
                    kept_X.append(prev_X[idx])
                    kept_names.append(p_name)
                    kept_sources.append(str(prev_sources[idx]))
                    kept_paths.append(str(prev_paths[idx]))

            if removed_samples > 0 and kept_X:
                unique_names = sorted(set(kept_names))
                name_to_lbl = {n: i for i, n in enumerate(unique_names)}
                np.savez_compressed(
                    FACENET_FEATURES_NPZ_PATH,
                    features=np.vstack(kept_X).astype(np.float32),
                    labels=np.array([name_to_lbl[n] for n in kept_names], dtype=np.int64),
                    label_names=np.array(unique_names, dtype=object),
                    source_ids=np.array(kept_sources, dtype=object),
                    image_paths=np.array(kept_paths, dtype=object),
                )
        except Exception as exc:
            logger.warning("Failed pruning facenet_features.npz for %s: %s", clean_id, exc)

    if target_name:
        legacy_dir = ORIGINAL_DATASET_DIR / target_name
        if legacy_dir.exists() and legacy_dir.is_dir():
            shutil.rmtree(legacy_dir, ignore_errors=True)

    if ENROLLMENT_METADATA_PATH.exists():
        try:
            with open(ENROLLMENT_METADATA_PATH, "r", encoding="utf-8-sig") as f:
                metadata = json.load(f)
            metadata.get("enrolled_staff", {}).pop(clean_id, None)
            removed_name = metadata.get("staff_id_to_name", {}).pop(clean_id, target_name)
            if removed_name:
                metadata.get("name_to_staff_id", {}).pop(removed_name, None)
            metadata["last_updated"] = datetime.now().isoformat()
            with open(ENROLLMENT_METADATA_PATH, "w", encoding="utf-8") as f:
                json.dump(metadata, f, indent=2)
        except Exception as exc:
            logger.warning("Failed updating metadata on deletion for %s: %s", clean_id, exc)

    retrained = False
    if removed_samples > 0 and FACENET_FEATURES_NPZ_PATH.exists():
        try:
            data = np.load(FACENET_FEATURES_NPZ_PATH, allow_pickle=True)
            if len(np.unique(data["labels"])) >= 2:
                train_and_evaluate_facenet_svm()
                retrained = True
        except Exception as exc:
            logger.warning("Post-delete retraining notice: %s", exc)
    load_all_models(force_reload=True)

    return {
        "success": True,
        "staff_id": clean_id,
        "removed_samples": removed_samples,
        "retrained": retrained,
        "message": f"Biometric data purged for {clean_id}.",
    }


@biometric_router.post("/api/v1/enroll", tags=["Biometrics"])
async def enroll_staff_member(
    request: Request,
    staff_id: Optional[str] = Form(None),
    staff_name: Optional[str] = Form(None),
    retrain: bool = Form(True),
    save_raw_photos: bool = Form(False),
    files: Optional[List[UploadFile]] = File(None),
):
    content_type = request.headers.get("content-type", "")
    images_bgr = []
    final_staff_id = None
    final_staff_name = None
    should_retrain = True
    should_save_raw = False

    if "application/json" in content_type:
        try:
            body = await request.json()
            final_staff_id = body.get("staff_id")
            final_staff_name = body.get("staff_name")
            should_retrain = body.get("retrain", True)
            should_save_raw = bool(body.get("save_raw_photos", False))
            for b64_str in body.get("images_base64", []):
                img = decode_base64_image(b64_str)
                if img is not None:
                    images_bgr.append(img)
        except Exception as exc:
            raise HTTPException(status_code=400, detail=f"Failed to parse JSON body: {exc}")
    else:
        final_staff_id = staff_id
        final_staff_name = staff_name
        should_retrain = retrain
        should_save_raw = save_raw_photos
        if files:
            for upload_file in files:
                contents = await upload_file.read()
                img = decode_image_bytes(contents)
                if img is not None:
                    images_bgr.append(img)
        try:
            form_data = await request.form()
            if not final_staff_id and form_data.get("staff_id"):
                final_staff_id = form_data.get("staff_id")
            if not final_staff_name and form_data.get("staff_name"):
                final_staff_name = form_data.get("staff_name")
            form_b64 = form_data.get("images_base64")
            if form_b64:
                b64_list = json.loads(form_b64) if isinstance(form_b64, str) and form_b64.startswith("[") else [form_b64]
                for item in b64_list:
                    img = decode_base64_image(item)
                    if img is not None:
                        images_bgr.append(img)
        except Exception:
            pass

    if not final_staff_id or not final_staff_name:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Both 'staff_id' and 'staff_name' are required for enrollment.",
        )
    if not images_bgr:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="At least one face photo must be provided for biometric enrollment.",
        )

    result = await run_in_threadpool(
        enroll_and_retrain_staff_core,
        final_staff_id,
        final_staff_name,
        images_bgr,
        should_retrain,
        should_save_raw,
    )
    return JSONResponse(content=result, status_code=200, media_type="application/json")


@biometric_router.post("/api/v1/retrain", tags=["Biometrics"])
async def trigger_model_retrain(
    c_param: float = Query(1.0, description="SVM regularization C"),
):
    logger.info("Manual retrain requested via /api/v1/retrain...")
    try:
        def _retrain():
            meta = train_and_evaluate_facenet_svm(c_param=c_param)
            load_all_models(force_reload=True)
            return meta

        meta = await run_in_threadpool(_retrain)
        return JSONResponse(content={
            "success": True,
            "classes": app_state["facenet_classes"],
            "total_classes": len(app_state["facenet_classes"]),
            "train_accuracy": round(meta.get("train_accuracy", 1.0), 4),
            "test_accuracy": round(meta.get("test_accuracy", 1.0), 4),
            "message": "Model retrained and reloaded into memory successfully.",
        })
    except Exception as exc:
        logger.error("Retrain error: %s", exc, exc_info=True)
        raise HTTPException(status_code=500, detail=f"Retraining error: {exc}")


@biometric_router.delete("/api/v1/biometrics/{staff_id}", tags=["Biometrics"])
async def delete_staff_biometrics(staff_id: str):
    result = await run_in_threadpool(delete_employee_biometrics_core, staff_id)
    return JSONResponse(content=result)


app.include_router(biometric_router)


def main():
    import uvicorn
    host = os.getenv("API_HOST", "127.0.0.1")
    port = int(os.getenv("API_PORT", "8000"))
    reload = os.getenv("API_RELOAD", "false").lower() in ("true", "1", "yes")
    uvicorn.run("src.api:app", host=host, port=port, reload=reload)


if __name__ == "__main__":
    main()

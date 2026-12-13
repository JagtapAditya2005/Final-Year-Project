"""
Real-time webcam inference module for face recognition and identity prediction using FaceNet.
Captures live frames, detects faces using MediaPipe BlazeFace, crops and resizes faces,
extracts 512-dimensional facial embeddings using FaceNet (InceptionResnetV1 pretrained on VGGFace2),
predicts enrolled staff identities with calibrated RBF SVM, performs open-set unknown rejection
via class centroid cosine similarity, draws bounding boxes and labels, and handles unknown faces gracefully.
"""

import argparse
import logging
from pathlib import Path
import sys
import time
from typing import Optional

import cv2
import joblib
import numpy as np

from src.config import (
    BOX_COLOR_BGR,
    CAMERA_INDEX,
    CROP_MARGIN,
    FACENET_CENTROIDS_PATH,
    FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    FACENET_LABEL_ENCODER_PATH,
    FACENET_PRETRAINED_DATASET,
    FACENET_SCALER_PATH,
    FACENET_SVM_MODEL_PATH,
    MODELS_DIR,
    SMOOTHING_WINDOW_SIZE,
    TARGET_CROP_SIZE,
)
from src.utils import (
    FaceNetFeatureExtractor,
    MediaPipeFaceDetector,
    TemporalPredictionSmoother,
    draw_face_annotation,
)

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("predict_webcam")


def verify_model_artifacts() -> bool:
    """
    Checks that all required FaceNet trained model artifacts exist before starting camera.
    """
    required_files = [
        ("FaceNet SVM Model", FACENET_SVM_MODEL_PATH),
        ("FaceNet Scaler / Normalizer", FACENET_SCALER_PATH),
        ("FaceNet Label Encoder", FACENET_LABEL_ENCODER_PATH),
        ("FaceNet Class Centroids", FACENET_CENTROIDS_PATH),
    ]

    missing = []
    for name, path in required_files:
        if not path.exists():
            missing.append(f"  - {name}: {path}")

    if missing:
        print("\n" + "=" * 70)
        print("[ERROR] Required FaceNet model artifacts are missing:")
        for m in missing:
            print(m)
        print("\nPlease extract features and train the FaceNet model first:")
        print("  python -m src.extract_facenet_features")
        print("  python -m src.train_facenet_svm")
        print("=" * 70 + "\n")
        return False

    return True


# Alias for backward compatibility
verify_facenet_artifacts = verify_model_artifacts


def run_webcam_inference(
    camera_index: int = CAMERA_INDEX,
    confidence_threshold: float = FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    similarity_threshold: float = FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    smoothing_window: int = SMOOTHING_WINDOW_SIZE,
    no_smoothing: bool = False,
    pretrained: str = FACENET_PRETRAINED_DATASET,
    device: Optional[str] = None,
):
    """
    Launches live webcam feed for real-time face identity prediction using FaceNet + SVM.
    """
    if not verify_model_artifacts():
        sys.exit(1)

    # 1. Load trained artifacts once at startup
    logger.info("Loading FaceNet SVM classifier from %s...", FACENET_SVM_MODEL_PATH)
    svm_model = joblib.load(FACENET_SVM_MODEL_PATH)

    logger.info("Loading FaceNet feature normalizer from %s...", FACENET_SCALER_PATH)
    scaler = joblib.load(FACENET_SCALER_PATH)

    logger.info("Loading label mappings from %s...", FACENET_LABEL_ENCODER_PATH)
    label_info = joblib.load(FACENET_LABEL_ENCODER_PATH)
    classes = label_info["classes"]
    logger.info("Loaded enrolled classes (%d): %s", len(classes), classes)

    centroids = None
    if FACENET_CENTROIDS_PATH.exists():
        centroids = np.load(FACENET_CENTROIDS_PATH)
        logger.info("Loaded %d class centroids from %s", len(centroids), FACENET_CENTROIDS_PATH)

    # 2. Initialize MediaPipe Face Detector and FaceNet Feature Extractor
    logger.info("Initializing MediaPipe face detector...")
    detector = MediaPipeFaceDetector()

    logger.info("Initializing FaceNet (InceptionResnetV1 pretrained='%s')...", pretrained)
    extractor = FaceNetFeatureExtractor(pretrained=pretrained, device=device)

    # 3. Initialize Temporal Prediction Smoother
    effective_window = 1 if no_smoothing else smoothing_window
    smoother = TemporalPredictionSmoother(
        window_size=effective_window,
        confidence_threshold=confidence_threshold,
        similarity_threshold=similarity_threshold,
    )

    # 4. Open Webcam
    logger.info("Opening webcam at index %d...", camera_index)
    cap = cv2.VideoCapture(camera_index)

    if not cap.isOpened() and sys.platform.startswith("win"):
        logger.info("Retrying camera open with cv2.CAP_DSHOW backend...")
        cap = cv2.VideoCapture(camera_index, cv2.CAP_DSHOW)

    if not cap.isOpened():
        print("\n" + "=" * 70)
        print(f"[ERROR] Could not open webcam at index {camera_index}.")
        print("Troubleshooting steps:")
        print(" 1. Ensure your webcam is connected and not in use by another app.")
        print(" 2. Verify camera privacy permissions in Windows Settings.")
        print(" 3. Try '--camera-index 1' if you have an external USB webcam.")
        print("=" * 70 + "\n")
        detector.close()
        sys.exit(1)

    cap.set(cv2.CAP_PROP_FRAME_WIDTH, 1280)
    cap.set(cv2.CAP_PROP_FRAME_HEIGHT, 720)

    window_title = "FaceNet Face Recognition (Press 'Q' to exit)"
    cv2.namedWindow(window_title, cv2.WINDOW_AUTOSIZE)

    print("\n" + "=" * 70)
    print(" LIVE FACENET + SVM WEBCAM RECOGNITION ACTIVE")
    print("=" * 70)
    print(f"Recognized Classes:     {', '.join(classes)}")
    print(f"Embedding Backbone:     FaceNet InceptionResnetV1 (dim={extractor.embedding_dimension})")
    print(f"Confidence Threshold:   {confidence_threshold * 100:.0f}% (calibrated SVM probability)")
    print(f"Similarity Threshold:   {similarity_threshold * 100:.0f}% (cosine similarity to centroid)")
    print(f"Smoothing Window:       {effective_window} frames")
    print("Controls:               Press 'Q' to quit.")
    print("=" * 70 + "\n")

    prev_time = time.time()
    fps = 0.0

    try:
        while True:
            ret, frame = cap.read()
            if not ret or frame is None:
                logger.warning("Failed to grab frame from webcam. Retrying...")
                time.sleep(0.05)
                continue

            curr_time = time.time()
            time_diff = curr_time - prev_time
            if time_diff > 0:
                fps = 0.9 * fps + 0.1 * (1.0 / time_diff)
            prev_time = curr_time

            # 1. Detect faces using MediaPipe
            detections = detector.detect_faces(frame)
            current_boxes = []

            for det in detections:
                raw_box = det["box"]

                # 2. Crop with margin and resize to 160x160
                crop_res = detector.crop_face_with_margin(
                    image_bgr=frame,
                    box=raw_box,
                    margin=CROP_MARGIN,
                    target_size=TARGET_CROP_SIZE,
                )

                if crop_res is None:
                    continue

                cropped_face, expanded_box = crop_res
                current_boxes.append(expanded_box)

                # 3. Extract FaceNet embedding and normalize
                try:
                    feat = extractor.extract_features(cropped_face)
                    feat_scaled = scaler.transform(feat.reshape(1, -1))
                    feat_norm = feat / np.maximum(np.linalg.norm(feat), 1e-7)

                    # Compute maximum cosine similarity to enrolled class centroids
                    max_sim = 1.0
                    if centroids is not None:
                        cos_sims = np.dot(centroids, feat_norm)
                        max_sim = float(np.max(cos_sims))

                    # 4. Predict identity probabilities with calibrated SVM
                    probs = svm_model.predict_proba(feat_scaled)[0]

                    # 5. Open-set rejection and temporal smoothing
                    predicted_name, confidence = smoother.update(
                        box=expanded_box,
                        probs=probs,
                        classes=classes,
                        cosine_sim=max_sim,
                    )
                except Exception as exc:
                    logger.error("Error during FaceNet prediction: %s", exc)
                    predicted_name, confidence = "Unknown", 0.0

                # 6. Draw bounding box and readable label
                # Unverified faces display 'Face detected — identity not verified'
                draw_face_annotation(
                    frame_bgr=frame,
                    box=expanded_box,
                    name=predicted_name,
                    confidence=confidence,
                    box_color=BOX_COLOR_BGR,
                )

            smoother.cleanup_absent_tracks(current_boxes)

            # Draw HUD status overlay
            num_faces = len(detections)
            if num_faces == 0:
                status_suffix = "0 (No face detected)"
            else:
                status_suffix = f"{num_faces}"
            hud_text = f"FACENET + SVM | FPS: {fps:.1f} | Faces: {status_suffix}"
            cv2.putText(
                frame,
                hud_text,
                (10, 25),
                cv2.FONT_HERSHEY_SIMPLEX,
                0.6,
                (0, 255, 0),
                2,
                cv2.LINE_AA,
            )
            cv2.putText(
                frame,
                "Press 'Q' to Exit",
                (10, 50),
                cv2.FONT_HERSHEY_SIMPLEX,
                0.5,
                (200, 200, 200),
                1,
                cv2.LINE_AA,
            )

            cv2.imshow(window_title, frame)

            key = cv2.waitKey(1) & 0xFF
            if key in (ord("q"), ord("Q"), 27):
                logger.info("Exit key pressed. Closing webcam...")
                break

    except KeyboardInterrupt:
        logger.info("Keyboard interrupt received. Exiting...")
    finally:
        cap.release()
        cv2.destroyAllWindows()
        detector.close()
        logger.info("Webcam released and resources cleaned up.")


# Alias for backward compatibility
run_facenet_webcam_inference = run_webcam_inference


def main():
    parser = argparse.ArgumentParser(description="Run real-time webcam FaceNet + SVM face recognition.")
    parser.add_argument(
        "--camera-index",
        type=int,
        default=CAMERA_INDEX,
        help=f"Webcam index (default: {CAMERA_INDEX}).",
    )
    parser.add_argument(
        "--threshold",
        type=float,
        default=FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
        help=f"Confidence threshold for unknown rejection (default: {FACENET_DEFAULT_CONFIDENCE_THRESHOLD}).",
    )
    parser.add_argument(
        "--similarity-threshold",
        type=float,
        default=FACENET_DEFAULT_SIMILARITY_THRESHOLD,
        help=f"Cosine similarity threshold for open-set unknown rejection (default: {FACENET_DEFAULT_SIMILARITY_THRESHOLD}).",
    )
    parser.add_argument(
        "--smoothing-window",
        type=int,
        default=SMOOTHING_WINDOW_SIZE,
        help=f"Temporal smoothing window size in frames (default: {SMOOTHING_WINDOW_SIZE}).",
    )
    parser.add_argument(
        "--no-smoothing",
        action="store_true",
        help="Disable temporal smoothing for pure per-frame prediction.",
    )
    parser.add_argument(
        "--pretrained",
        type=str,
        default=FACENET_PRETRAINED_DATASET,
        help=f"FaceNet pretrained dataset (default: {FACENET_PRETRAINED_DATASET}).",
    )
    parser.add_argument(
        "--device",
        type=str,
        default=None,
        help="Computation device ('cpu' or 'cuda').",
    )
    args = parser.parse_args()

    run_webcam_inference(
        camera_index=args.camera_index,
        confidence_threshold=args.threshold,
        similarity_threshold=args.similarity_threshold,
        smoothing_window=args.smoothing_window,
        no_smoothing=args.no_smoothing,
        pretrained=args.pretrained,
        device=args.device,
    )


if __name__ == "__main__":
    main()

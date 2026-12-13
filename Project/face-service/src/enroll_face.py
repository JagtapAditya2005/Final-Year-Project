"""
Automatic webcam-based face enrollment module.
Captures up to 100 usable face images with real-time quality validation,
perceptual hash deduplication, guided pose instructions, and metadata tracking.
"""

import argparse
from datetime import datetime
import json
import logging
from pathlib import Path
import re
import sys
import time
from typing import Dict, List, Optional, Tuple

import cv2
import numpy as np

from src.config import (
    BOX_COLOR_BGR,
    BOX_THICKNESS,
    CAMERA_INDEX,
    CROP_MARGIN,
    DETECTION_CONFIDENCE_THRESHOLD,
    ENROLLMENT_BLUR_THRESHOLD,
    ENROLLMENT_COOLDOWN_SEC,
    ENROLLMENT_MAX_BRIGHTNESS,
    ENROLLMENT_METADATA_PATH,
    ENROLLMENT_MIN_BRIGHTNESS,
    ENROLLMENT_MIN_FACE_SIZE,
    ENROLLMENT_MIN_HAMMING_DIST,
    ENROLLMENT_TARGET_IMAGES,
    ORIGINAL_DATASET_DIR,
    SUPPORTED_IMAGE_EXTENSIONS,
    TARGET_CROP_SIZE,
    TEXT_BG_COLOR_BGR,
    TEXT_COLOR_BGR,
)
from src.utils import (
    MediaPipeFaceDetector,
    load_image_bgr,
    save_image_bgr,
)

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("enroll_face")


# Pose instruction schedule across 100 captures
INSTRUCTION_STAGES = [
    (0, 24, "LOOK STRAIGHT", "Look directly into the camera with a neutral expression"),
    (25, 49, "TURN SLIGHTLY LEFT", "Slowly tilt or turn your head slightly to your left"),
    (50, 74, "TURN SLIGHTLY RIGHT", "Slowly tilt or turn your head slightly to your right"),
    (75, 100, "CHANGE DISTANCE SLIGHTLY", "Move slightly closer or further from the camera"),
]


def get_current_instruction(capture_count: int) -> Tuple[str, str]:
    """Returns (stage_title, stage_detail) based on the current capture count."""
    for start_idx, end_idx, title, detail in INSTRUCTION_STAGES:
        if start_idx <= capture_count <= end_idx:
            return title, detail
    return "ENROLLMENT COMPLETE", "All requested face images captured successfully"


def sanitize_name(name: str) -> str:
    """Sanitizes user input for safe directory and filename usage."""
    cleaned = re.sub(r'[\\/*?:"<>|]', "", name.strip())
    cleaned = re.sub(r"\s+", "_", cleaned)
    return cleaned


def compute_dhash(image_bgr: np.ndarray, hash_size: int = 8) -> int:
    """
    Computes a 64-bit perceptual hash (average hash) for an image.
    Robust against minor sensor noise while capturing structural facial pose and lighting changes.
    """
    gray = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2GRAY)
    resized = cv2.resize(gray, (hash_size, hash_size), interpolation=cv2.INTER_AREA)
    mean_val = float(np.mean(resized))
    diff = resized > mean_val
    decimal_val = 0
    for bit in diff.flatten():
        decimal_val = (decimal_val << 1) | int(bit)
    return decimal_val


def hamming_distance(hash1: int, hash2: int) -> int:
    """Computes the Hamming bit distance between two 64-bit integer hashes."""
    return bin(hash1 ^ hash2).count("1")


def is_near_duplicate(
    candidate_hash: int,
    existing_hashes: List[int],
    min_dist: int = ENROLLMENT_MIN_HAMMING_DIST,
) -> bool:
    """Checks if candidate_hash is too similar to any previously accepted hash."""
    if not existing_hashes:
        return False
    min_observed = min(hamming_distance(candidate_hash, h) for h in existing_hashes)
    return min_observed < min_dist


def evaluate_face_quality(
    raw_frame_bgr: np.ndarray,
    box: Tuple[int, int, int, int],
    cropped_face_bgr: Optional[np.ndarray],
    blur_threshold: float = ENROLLMENT_BLUR_THRESHOLD,
    min_brightness: float = ENROLLMENT_MIN_BRIGHTNESS,
    max_brightness: float = ENROLLMENT_MAX_BRIGHTNESS,
    min_face_size: int = ENROLLMENT_MIN_FACE_SIZE,
) -> Tuple[bool, str]:
    """
    Evaluates whether a detected face meets all quality and clarity criteria.
    Returns:
        (is_valid: bool, feedback_message: str)
    """
    x, y, w, h = box

    # 1. Face size check
    if w < min_face_size or h < min_face_size:
        return False, "FACE TOO SMALL: Please move closer to the camera"

    if cropped_face_bgr is None or cropped_face_bgr.size == 0:
        return False, "INVALID FACE CROP: Face touching camera frame boundary"

    gray_face = cv2.cvtColor(cropped_face_bgr, cv2.COLOR_BGR2GRAY)

    # 2. Lighting / brightness check
    mean_val = float(np.mean(gray_face))
    if mean_val < min_brightness:
        return False, f"TOO DARK ({mean_val:.0f}): Increase lighting or face a light source"
    if mean_val > max_brightness:
        return False, f"TOO BRIGHT ({mean_val:.0f}): Reduce glare or direct backlight"

    # 3. Severe blur check using Laplacian variance
    lap_var = float(cv2.Laplacian(gray_face, cv2.CV_64F).var())
    if lap_var < blur_threshold:
        return False, f"BLURRY ({lap_var:.0f}): Hold steady and avoid rapid motion"

    return True, "READY"


def load_enrollment_metadata(metadata_path: Path = ENROLLMENT_METADATA_PATH) -> Dict:
    """Loads existing enrollment metadata dictionary or creates a fresh one."""
    if metadata_path.exists():
        try:
            with open(metadata_path, "r", encoding="utf-8") as f:
                return json.load(f)
        except Exception as exc:
            logger.warning("Could not read enrollment metadata: %s", exc)

    return {
        "enrolled_staff": {},
        "staff_id_to_name": {},
        "name_to_staff_id": {},
        "last_updated": None,
    }


def save_enrollment_metadata(
    metadata: Dict,
    metadata_path: Path = ENROLLMENT_METADATA_PATH,
):
    """Safely writes enrollment metadata to disk."""
    metadata["last_updated"] = datetime.now().isoformat()
    metadata_path.parent.mkdir(parents=True, exist_ok=True)
    with open(metadata_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    logger.info("Saved enrollment metadata to %s", metadata_path)


def draw_enrollment_hud(
    frame: np.ndarray,
    staff_id: str,
    staff_name: str,
    current_count: int,
    target_count: int,
    status_msg: str,
    is_capturing: bool,
    detected_box: Optional[Tuple[int, int, int, int]] = None,
) -> np.ndarray:
    """
    Renders an informative, high-visibility HUD on the live webcam frame.
    """
    display = frame.copy()
    h, w = display.shape[:2]

    # 1. Draw detected face bounding box if present
    if detected_box is not None:
        bx, by, bw, bh = detected_box
        box_color = (0, 255, 0) if is_capturing else BOX_COLOR_BGR
        cv2.rectangle(display, (bx, by), (bx + bw, by + bh), box_color, BOX_THICKNESS)

    # 2. Top Header Banner
    header_h = 75
    header_overlay = display.copy()
    cv2.rectangle(header_overlay, (0, 0), (w, header_h), (25, 25, 25), -1)
    cv2.addWeighted(header_overlay, 0.75, display, 0.25, 0, display)

    # Staff Info text
    cv2.putText(
        display,
        f"STAFF ENROLLMENT | ID: {staff_id} | Name: {staff_name}",
        (15, 26),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.65,
        (255, 255, 255),
        2,
        cv2.LINE_AA,
    )

    # Pose Instruction Header
    stage_title, stage_detail = get_current_instruction(current_count)
    cv2.putText(
        display,
        f">> {stage_title} <<  ({stage_detail})",
        (15, 56),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.55,
        (0, 255, 255),
        1,
        cv2.LINE_AA,
    )

    # 3. Bottom Status & Progress Banner
    bottom_h = 80
    bottom_y = h - bottom_h
    bottom_overlay = display.copy()
    cv2.rectangle(bottom_overlay, (0, bottom_y), (w, h), (25, 25, 25), -1)
    cv2.addWeighted(bottom_overlay, 0.75, display, 0.25, 0, display)

    # Progress bar calculation
    bar_x1 = 15
    bar_x2 = w - 15
    bar_y1 = bottom_y + 12
    bar_y2 = bottom_y + 28
    bar_w = bar_x2 - bar_x1

    # Bar background
    cv2.rectangle(display, (bar_x1, bar_y1), (bar_x2, bar_y2), (60, 60, 60), -1)
    # Filled progress
    ratio = min(1.0, current_count / max(1, target_count))
    fill_x2 = int(bar_x1 + ratio * bar_w)
    bar_color = (0, 220, 0) if ratio >= 1.0 else (255, 160, 0)
    if fill_x2 > bar_x1:
        cv2.rectangle(display, (bar_x1, bar_y1), (fill_x2, bar_y2), bar_color, -1)

    # Progress text
    progress_text = f"Images: {current_count}/{target_count} ({ratio * 100:.0f}%)"
    cv2.putText(
        display,
        progress_text,
        (bar_x1, bottom_y + 48),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.55,
        (255, 255, 255),
        1,
        cv2.LINE_AA,
    )

    # Quality Feedback text
    status_color = (0, 255, 0) if is_capturing else (0, 140, 255)
    cv2.putText(
        display,
        f"Status: {status_msg}",
        (bar_x1, bottom_y + 68),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.50,
        status_color,
        1,
        cv2.LINE_AA,
    )

    # Controls hint on bottom right
    controls_text = "[Q/ESC] Cancel | [R] Reset"
    (cw, _), _ = cv2.getTextSize(controls_text, cv2.FONT_HERSHEY_SIMPLEX, 0.45, 1)
    cv2.putText(
        display,
        controls_text,
        (w - cw - 15, bottom_y + 58),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.45,
        (180, 180, 180),
        1,
        cv2.LINE_AA,
    )

    return display


class AutoFaceEnrollmentSession:
    """
    Manages an automatic face enrollment capture session.
    """

    def __init__(
        self,
        staff_id: str,
        staff_name: str,
        target_count: int = ENROLLMENT_TARGET_IMAGES,
        camera_index: int = CAMERA_INDEX,
        output_original_dir: Path = ORIGINAL_DATASET_DIR,
        metadata_path: Path = ENROLLMENT_METADATA_PATH,
        min_hamming_dist: int = ENROLLMENT_MIN_HAMMING_DIST,
        cooldown_sec: float = ENROLLMENT_COOLDOWN_SEC,
        blur_threshold: float = ENROLLMENT_BLUR_THRESHOLD,
    ):
        self.staff_id = sanitize_name(staff_id)
        self.staff_name = sanitize_name(staff_name)
        self.target_count = target_count
        self.camera_index = camera_index
        self.output_original_dir = output_original_dir / self.staff_name
        self.metadata_path = metadata_path
        self.min_hamming_dist = min_hamming_dist
        self.cooldown_sec = cooldown_sec
        self.blur_threshold = blur_threshold

        self.accepted_crops: List[np.ndarray] = []
        self.accepted_hashes: List[int] = []
        self.last_capture_time = 0.0

    def get_next_image_index(self) -> int:
        """Finds next index to prevent overwriting existing files in target folder."""
        if not self.output_original_dir.exists():
            return 1

        existing_indices = []
        for f in self.output_original_dir.iterdir():
            if f.is_file() and f.suffix.lower() in SUPPORTED_IMAGE_EXTENSIONS:
                # Match numbers at end of filename like _001, _1, etc.
                match = re.search(r"(\d+)(?=\.[^.]+$)", f.name)
                if match:
                    try:
                        existing_indices.append(int(match.group(1)))
                    except ValueError:
                        pass

        return max(existing_indices, default=0) + 1

    def process_frame(
        self,
        frame_bgr: np.ndarray,
        detector: MediaPipeFaceDetector,
    ) -> Tuple[bool, str, Optional[Tuple[int, int, int, int]]]:
        """
        Processes a single frame for enrollment.
        Returns:
            (captured: bool, status_message: str, detected_box: Optional[box])
        """
        if len(self.accepted_crops) >= self.target_count:
            return False, "TARGET REACHED", None

        now = time.time()
        if now - self.last_capture_time < self.cooldown_sec:
            return False, "PACING: Steady...", None

        detections = detector.detect_faces(frame_bgr)

        if len(detections) == 0:
            return False, "NO FACE DETECTED: Center face in frame", None

        if len(detections) > 1:
            return False, f"MULTIPLE FACES ({len(detections)}): Ensure only one person is in frame", None

        best_det = detections[0]
        raw_box = best_det["box"]

        # 160x160 Face Crop matching project pipeline
        crop_res = detector.crop_face_with_margin(
            image_bgr=frame_bgr,
            box=raw_box,
            margin=CROP_MARGIN,
            target_size=TARGET_CROP_SIZE,
        )

        if crop_res is None:
            return False, "INVALID FACE BOUNDARY: Keep full face inside frame", raw_box

        cropped_face, expanded_box = crop_res

        # Quality evaluation
        is_valid, reason = evaluate_face_quality(
            raw_frame_bgr=frame_bgr,
            box=raw_box,
            cropped_face_bgr=cropped_face,
            blur_threshold=self.blur_threshold,
        )

        if not is_valid:
            return False, reason, raw_box

        # Perceptual hash similarity check
        face_hash = compute_dhash(cropped_face)
        if is_near_duplicate(face_hash, self.accepted_hashes, self.min_hamming_dist):
            stage_title, _ = get_current_instruction(len(self.accepted_crops))
            return False, f"MOVE SLIGHTLY: Need pose variation for '{stage_title}'", raw_box

        # Accept frame!
        self.accepted_crops.append(cropped_face)
        self.accepted_hashes.append(face_hash)
        self.last_capture_time = now

        return True, "CAPTURED! Hold pose variation...", raw_box

    def save_enrolled_images(self, auto_retrain: bool = True) -> Dict:
        """
        Saves all accepted face crops to dataset/original/<staff_name>/ without overwriting existing files,
        and updates enrollment metadata. Automatically retrains the model if auto_retrain is True.
        """
        if not self.accepted_crops:
            logger.warning("No accepted crops to save.")
            return {"saved_count": 0, "files": []}

        self.output_original_dir.mkdir(parents=True, exist_ok=True)

        start_idx = self.get_next_image_index()
        timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        saved_files = []

        for i, crop_bgr in enumerate(self.accepted_crops):
            file_idx = start_idx + i
            orig_filename = f"{self.staff_name}_{self.staff_id}_{timestamp}_{file_idx:03d}.jpg"
            orig_path = self.output_original_dir / orig_filename

            # Save in dataset/original/<staff_name>/
            save_image_bgr(orig_path, crop_bgr)
            saved_files.append(str(orig_path))

        # Update enrollment metadata
        meta = load_enrollment_metadata(self.metadata_path)
        meta["enrolled_staff"][self.staff_id] = {
            "staff_id": self.staff_id,
            "staff_name": self.staff_name,
            "folder_path": str(self.output_original_dir),
            "enrolled_at": datetime.now().isoformat(),
            "total_images": len(saved_files),
            "image_files": [Path(p).name for p in saved_files],
            "status": "ENROLLED",
        }
        meta["staff_id_to_name"][self.staff_id] = self.staff_name
        meta["name_to_staff_id"][self.staff_name] = self.staff_id
        save_enrollment_metadata(meta, self.metadata_path)

        logger.info(
            "Successfully saved %d images for staff %s (%s) to %s",
            len(saved_files),
            self.staff_name,
            self.staff_id,
            self.output_original_dir,
        )

        if auto_retrain:
            try:
                from src.retrain_model import run_full_retraining
                logger.info("Automatically retraining FaceNet model for '%s'...", self.staff_name)
                run_full_retraining()
                logger.info("Retraining complete. Model is ready to predict!")
            except Exception as exc:
                logger.warning("Automatic model retraining notice: %s", exc)

        return {
            "saved_count": len(saved_files),
            "files": saved_files,
            "output_dir": str(self.output_original_dir),
        }


def run_webcam_enrollment(
    staff_id: str,
    staff_name: str,
    target_count: int = ENROLLMENT_TARGET_IMAGES,
    camera_index: int = CAMERA_INDEX,
) -> bool:
    """
    Launches interactive automatic webcam enrollment.
    """
    session = AutoFaceEnrollmentSession(
        staff_id=staff_id,
        staff_name=staff_name,
        target_count=target_count,
        camera_index=camera_index,
    )

    detector = MediaPipeFaceDetector(min_detection_confidence=DETECTION_CONFIDENCE_THRESHOLD)

    # Open webcam
    logger.info("Connecting to webcam at index %d...", camera_index)
    cap = cv2.VideoCapture(camera_index)

    if not cap.isOpened() and sys.platform.startswith("win"):
        logger.info("Retrying camera with DirectShow backend...")
        cap = cv2.VideoCapture(camera_index, cv2.CAP_DSHOW)

    if not cap.isOpened():
        print("\n" + "=" * 70)
        print(f"[ERROR] Could not open webcam at index {camera_index}.")
        print("Troubleshooting steps:")
        print(" 1. Ensure your webcam is plugged in and desktop apps have camera access in Windows Settings.")
        print(" 2. Close other apps using the camera (Zoom, Teams, Chrome).")
        print(" 3. Try with '--camera-index 1' if you have an external webcam.")
        print("=" * 70 + "\n")
        detector.close()
        return False

    cap.set(cv2.CAP_PROP_FRAME_WIDTH, 640)
    cap.set(cv2.CAP_PROP_FRAME_HEIGHT, 480)

    window_name = f"Face Enrollment: {staff_name} ({staff_id}) - Press 'Q' or ESC to Cancel"
    cv2.namedWindow(window_name, cv2.WINDOW_AUTOSIZE)

    print("\n" + "=" * 70)
    print(f" STARTING AUTOMATIC FACE ENROLLMENT: {staff_name} (ID: {staff_id})")
    print("=" * 70)
    print(f"Target Images:   {target_count} genuine photos")
    print("Instructions:    Follow on-screen pose prompts (Straight -> Left -> Right -> Distance)")
    print("Controls:        [Q] or [ESC] to Cancel | [R] to Reset count")
    print("=" * 70 + "\n")

    current_status = "Waiting for face..."
    is_capturing = False

    try:
        while True:
            ret, frame = cap.read()
            if not ret or frame is None:
                logger.error("Failed to read frame from webcam.")
                time.sleep(0.05)
                continue

            # Process frame for automatic enrollment
            captured, status_msg, detected_box = session.process_frame(frame, detector)
            if captured:
                is_capturing = True
                current_status = f"Captured {len(session.accepted_crops)}/{target_count}"
            else:
                is_capturing = False
                current_status = status_msg

            # Draw HUD
            hud_frame = draw_enrollment_hud(
                frame=frame,
                staff_id=session.staff_id,
                staff_name=session.staff_name,
                current_count=len(session.accepted_crops),
                target_count=target_count,
                status_msg=current_status,
                is_capturing=is_capturing,
                detected_box=detected_box,
            )

            cv2.imshow(window_name, hud_frame)

            # Check completion
            if len(session.accepted_crops) >= target_count:
                print(f"\n[SUCCESS] Completed capture of {target_count} genuine face images!")
                # Show completion message on frame for 1.5 seconds
                done_frame = draw_enrollment_hud(
                    frame=frame,
                    staff_id=session.staff_id,
                    staff_name=session.staff_name,
                    current_count=target_count,
                    target_count=target_count,
                    status_msg="ENROLLMENT COMPLETE! Saving images...",
                    is_capturing=True,
                    detected_box=detected_box,
                )
                cv2.imshow(window_name, done_frame)
                cv2.waitKey(1500)
                session.save_enrolled_images()
                return True

            # Handle key events
            key = cv2.waitKey(1) & 0xFF
            if key in (27, ord("q"), ord("Q")):
                print("\n[CANCELLED] Enrollment cancelled by user.")
                if len(session.accepted_crops) > 0:
                    choice = input(
                        f"Captured {len(session.accepted_crops)}/{target_count} images. Save partial captures? [y/N]: "
                    ).strip().lower()
                    if choice == "y":
                        session.save_enrolled_images()
                    else:
                        print("Partial captures discarded.")
                return False
            elif key in (ord("r"), ord("R")):
                session.accepted_crops.clear()
                session.accepted_hashes.clear()
                print("\n[RESET] Enrollment session reset to 0 images.")

    finally:
        cap.release()
        cv2.destroyAllWindows()
        detector.close()


def simulate_enrollment_from_folder(
    staff_id: str,
    staff_name: str,
    input_folder: Path,
    target_count: int = ENROLLMENT_TARGET_IMAGES,
) -> Dict:
    """
    Simulation mode for automated testing without requiring a physical webcam.
    Processes images from a directory through the enrollment validation and hashing pipeline.
    """
    session = AutoFaceEnrollmentSession(
        staff_id=staff_id,
        staff_name=staff_name,
        target_count=target_count,
    )
    detector = MediaPipeFaceDetector(min_detection_confidence=DETECTION_CONFIDENCE_THRESHOLD)

    files = sorted([
        f for f in input_folder.iterdir()
        if f.is_file() and f.suffix.lower() in SUPPORTED_IMAGE_EXTENSIONS
    ])

    results = {
        "total_files": len(files),
        "captured": 0,
        "rejected": 0,
        "reasons": [],
    }

    try:
        for f in files:
            img = load_image_bgr(f)
            if img is None:
                results["rejected"] += 1
                results["reasons"].append(f"Unreadable file: {f.name}")
                continue

            # Bypass temporal cooldown in simulation mode
            session.last_capture_time = 0.0
            captured, status_msg, _ = session.process_frame(img, detector)
            if captured:
                results["captured"] += 1
            else:
                results["rejected"] += 1
                results["reasons"].append(f"{f.name}: {status_msg}")

            if len(session.accepted_crops) >= target_count:
                break

        if session.accepted_crops:
            save_info = session.save_enrolled_images()
            results.update(save_info)

    finally:
        detector.close()

    return results


def main():
    parser = argparse.ArgumentParser(description="Automatic Webcam Face Enrollment Module.")
    parser.add_argument("--staff-id", type=str, default=None, help="Staff identification code (e.g. EMP006).")
    parser.add_argument("--staff-name", type=str, default=None, help="Staff full name (e.g. Rohit_Sharma).")
    parser.add_argument(
        "--target-count",
        type=int,
        default=ENROLLMENT_TARGET_IMAGES,
        help=f"Number of genuine face photos to capture (default: {ENROLLMENT_TARGET_IMAGES}).",
    )
    parser.add_argument(
        "--camera-index",
        type=int,
        default=CAMERA_INDEX,
        help=f"Webcam index (default: {CAMERA_INDEX}).",
    )
    parser.add_argument(
        "--simulate-from",
        type=Path,
        default=None,
        help="Optional directory of test images to simulate enrollment without a physical webcam.",
    )
    args = parser.parse_args()

    # Simulation mode for testing
    if args.simulate_from:
        staff_id = args.staff_id or "TEST_001"
        staff_name = args.staff_name or "Test_Staff"
        res = simulate_enrollment_from_folder(
            staff_id=staff_id,
            staff_name=staff_name,
            input_folder=args.simulate_from,
            target_count=args.target_count,
        )
        print(f"\n[SIMULATION RESULT] Captured: {res['captured']}, Rejected: {res['rejected']}")
        return

    # Interactive prompt if arguments not provided on CLI
    staff_id = args.staff_id
    staff_name = args.staff_name

    print("\n" + "=" * 70)
    print(" STAFF BIOMETRIC FACE ENROLLMENT")
    print("=" * 70)

    while not staff_id:
        staff_id = input("Enter Staff ID (e.g., EMP006): ").strip()
        if not staff_id:
            print("Staff ID cannot be empty. Please enter a valid ID.")

    while not staff_name:
        staff_name = input("Enter Staff Name (e.g., Rohit_Sharma): ").strip()
        if not staff_name:
            print("Staff Name cannot be empty. Please enter a valid name.")

    success = run_webcam_enrollment(
        staff_id=staff_id,
        staff_name=staff_name,
        target_count=args.target_count,
        camera_index=args.camera_index,
    )

    if success:
        print("\n" + "=" * 70)
        print(f"[NEXT STEP] Staff '{staff_name}' has been successfully enrolled!")
        print("To retrain the face recognition model with this new staff member:")
        print("  python -m src.retrain_model")
        print("=" * 70 + "\n")


if __name__ == "__main__":
    main()

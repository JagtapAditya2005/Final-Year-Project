"""
Dataset validation script for the Face-Name Prediction System.
Checks folder names, image counts, supported formats, corrupted files,
and verifies face detectability using MediaPipe.
"""

import argparse
import logging
from pathlib import Path
import sys
from typing import Dict, List

from src.config import (
    ORIGINAL_DATASET_DIR,
    SUPPORTED_IMAGE_EXTENSIONS,
    TARGET_CROP_SIZE,
)
from src.utils import (
    MediaPipeFaceDetector,
    load_image_bgr,
)

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("validate_dataset")


def validate_dataset(
    original_dir: Path = ORIGINAL_DATASET_DIR,
    min_images_per_person: int = 5,
    check_faces: bool = True,
) -> Dict:
    """
    Validates original face dataset structure and images.
    Returns a dictionary report with status and details per identity.
    """
    report = {
        "is_valid": True,
        "total_identities": 0,
        "total_images": 0,
        "valid_images": 0,
        "identities": {},
        "issues": [],
        "warnings": [],
    }

    if not original_dir.exists():
        report["is_valid"] = False
        report["issues"].append(f"Original dataset folder not found: {original_dir}")
        return report

    # Find all identity folders (ignoring hidden files)
    identity_dirs = [d for d in original_dir.iterdir() if d.is_dir() and not d.name.startswith(".")]

    report["total_identities"] = len(identity_dirs)

    if len(identity_dirs) == 0:
        report["is_valid"] = False
        report["issues"].append(
            f"No identity folders found in {original_dir}. "
            "Create subfolders for each person (e.g. Rahul, Friend_2, etc.)."
        )
        return report

    if len(identity_dirs) < 2:
        report["warnings"].append(
            f"Found only {len(identity_dirs)} identity folder. At least 2 identities are required for multiclass classification."
        )

    # Initialize face detector if requested
    detector = None
    if check_faces:
        try:
            detector = MediaPipeFaceDetector()
        except Exception as exc:
            logger.warning("Could not initialize MediaPipe face detector: %s. Face checks will be skipped.", exc)
            check_faces = False

    try:
        for p_dir in sorted(identity_dirs, key=lambda d: d.name):
            person_name = p_dir.name
            files = [f for f in p_dir.iterdir() if f.is_file() and not f.name.startswith(".")]

            person_info = {
                "folder_path": str(p_dir),
                "total_files": len(files),
                "valid_images": 0,
                "corrupted_images": [],
                "unsupported_files": [],
                "images_without_face": [],
                "images_with_multiple_faces": [],
                "face_detection_passes": 0,
            }

            for file_path in files:
                ext = file_path.suffix.lower()
                if ext not in SUPPORTED_IMAGE_EXTENSIONS:
                    person_info["unsupported_files"].append(file_path.name)
                    report["warnings"].append(
                        f"Unsupported file format '{file_path.name}' in {person_name}. Supported: {SUPPORTED_IMAGE_EXTENSIONS}"
                    )
                    continue

                report["total_images"] += 1
                img_bgr = load_image_bgr(file_path)

                if img_bgr is None:
                    person_info["corrupted_images"].append(file_path.name)
                    report["issues"].append(f"Corrupted or unreadable image: {file_path}")
                    continue

                person_info["valid_images"] += 1
                report["valid_images"] += 1

                if check_faces and detector is not None:
                    detections = detector.detect_faces(img_bgr)
                    if len(detections) == 0:
                        # Allow pre-cropped face images matching target crop size (e.g. from enrollment)
                        if img_bgr.shape[0] == TARGET_CROP_SIZE[1] and img_bgr.shape[1] == TARGET_CROP_SIZE[0]:
                            person_info["face_detection_passes"] += 1
                        else:
                            person_info["images_without_face"].append(file_path.name)
                            report["issues"].append(f"No face detected by MediaPipe in {person_name}/{file_path.name}")
                    elif len(detections) > 1:
                        person_info["images_with_multiple_faces"].append(file_path.name)
                        report["warnings"].append(
                            f"Multiple faces ({len(detections)}) detected in {person_name}/{file_path.name}. "
                            "Primary face with highest confidence will be selected."
                        )
                        person_info["face_detection_passes"] += 1
                    else:
                        person_info["face_detection_passes"] += 1

            if person_info["valid_images"] < min_images_per_person:
                report["warnings"].append(
                    f"'{person_name}' has {person_info['valid_images']} valid images (recommended: >= {min_images_per_person})."
                )

            report["identities"][person_name] = person_info

    finally:
        if detector is not None:
            detector.close()

    # Determine overall validity
    has_critical_issues = len(report["issues"]) > 0 or report["valid_images"] == 0
    report["is_valid"] = not has_critical_issues

    return report


def print_validation_report(report: Dict) -> None:
    """Pretty prints the validation report in terminal."""
    print("\n" + "=" * 70)
    print(" DATASET VALIDATION REPORT")
    print("=" * 70)
    print(f"Total Identity Folders: {report['total_identities']}")
    print(f"Total Images Found:     {report['total_images']}")
    print(f"Valid Readable Images:  {report['valid_images']}")
    print("-" * 70)
    print(f"{'Identity Name':<20} | {'Valid Imgs':<10} | {'Faces Detected':<14} | {'Status'}")
    print("-" * 70)

    for person_name, info in report["identities"].items():
        v_count = info["valid_images"]
        f_count = info["face_detection_passes"]
        if v_count >= 5 and f_count >= 5:
            status = "READY"
        elif v_count == 0:
            status = "EMPTY / NO IMAGES"
        elif v_count < 5:
            status = f"NEED {5 - v_count} MORE"
        elif f_count < v_count:
            status = f"FACE MISSING ({v_count - f_count})"
        else:
            status = "PARTIAL"

        print(f"{person_name:<20} | {v_count:<10} | {f_count:<14} | {status}")

    print("-" * 70)

    if report["warnings"]:
        print(f"\n[!] Warnings ({len(report['warnings'])}):")
        for warn in report["warnings"][:10]:
            print(f"  - {warn}")
        if len(report["warnings"]) > 10:
            print(f"  ... and {len(report['warnings']) - 10} more warnings.")

    if report["issues"]:
        print(f"\n[X] Issues ({len(report['issues'])}):")
        for issue in report["issues"][:10]:
            print(f"  - {issue}")
        if len(report["issues"]) > 10:
            print(f"  ... and {len(report['issues']) - 10} more issues.")

    print("\n" + "=" * 70)
    if report["is_valid"] and report["valid_images"] >= 25:
        print("[SUCCESS] Dataset validation passed! Ready for augmentation and feature extraction.")
    elif report["valid_images"] == 0:
        print("[INFO] No images have been added yet.")
        print("Please place 5 clear face photos per person inside 'dataset/original/<PersonName>/'.")
        print("Supported formats: .jpg, .jpeg, .png")
    else:
        print("[NOTICE] Please resolve the issues above before model training.")
    print("=" * 70 + "\n")


def main():
    parser = argparse.ArgumentParser(description="Validate original face dataset for training.")
    parser.add_argument(
        "--dataset-dir",
        type=Path,
        default=ORIGINAL_DATASET_DIR,
        help="Path to original dataset folder.",
    )
    parser.add_argument(
        "--min-images",
        type=int,
        default=5,
        help="Minimum required images per person (default: 5).",
    )
    parser.add_argument(
        "--no-face-check",
        action="store_true",
        help="Skip MediaPipe face detection check.",
    )
    args = parser.parse_args()

    report = validate_dataset(
        original_dir=args.dataset_dir,
        min_images_per_person=args.min_images,
        check_faces=not args.no_face_check,
    )
    print_validation_report(report)

    # Return exit code: 0 if valid and has images, 1 if critical issues or 0 images
    sys.exit(0 if (report["is_valid"] and report["valid_images"] > 0) else 1)


if __name__ == "__main__":
    main()

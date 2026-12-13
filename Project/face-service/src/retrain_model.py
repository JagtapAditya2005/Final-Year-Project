"""
Retraining pipeline module after new staff enrollment for FaceNet + SVM.
Retrains the multiclass SVM and class centroids directly on enrolled face images
in dataset/original/ using FaceNet (InceptionResnetV1) embeddings.
"""

import argparse
import logging
from pathlib import Path
from typing import Dict

from src.config import ORIGINAL_DATASET_DIR
from src.extract_facenet_features import extract_all_facenet_features
from src.train_facenet_svm import train_and_evaluate_facenet_svm
from src.validate_dataset import validate_dataset

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("retrain_model")


def run_full_retraining(
    c_param: float = 1.0,
    test_size: float = 0.20,
    dataset_dir: Path = ORIGINAL_DATASET_DIR,
) -> Dict:
    """
    Executes simplified, clean FaceNet retraining:
    1. Validates enrolled dataset in dataset/original/.
    2. Extracts 512-dim FaceNet embeddings directly from enrolled face crops.
    3. Trains multiclass SVM, computes unit hypersphere class centroids, and saves all artifacts.
    """
    print("\n" + "=" * 70)
    print(" STEP 1: VALIDATING DATASET")
    print("=" * 70)
    val_report = validate_dataset(original_dir=dataset_dir, check_faces=False)
    if not val_report["is_valid"]:
        raise ValueError(f"Dataset validation failed: {val_report['issues']}")

    for name, info in val_report["identities"].items():
        print(f" - {name:<16}: {info['valid_images']:>3} images -> Strategy: GENUINE ENROLLED")

    print("\n" + "=" * 70)
    print(" STEP 2: EXTRACTING FACENET FEATURE EMBEDDINGS (InceptionResnetV1)")
    print("=" * 70)
    features, labels, label_names, source_ids = extract_all_facenet_features(dataset_dir=dataset_dir)

    print("\n" + "=" * 70)
    print(" STEP 3: TRAINING MULTICLASS SVM & COMPUTING CLASS CENTROIDS")
    print("=" * 70)
    meta = train_and_evaluate_facenet_svm(
        c_param=c_param,
        test_size=test_size,
    )

    print("\n" + "=" * 70)
    print(" [SUCCESS] FACENET MODEL RETRAINING COMPLETE!")
    print("=" * 70)
    print(f"Enrolled Identities ({len(label_names)}): {', '.join(label_names)}")
    print(f"Total Feature Samples: {len(features)}")
    print(f"Training Accuracy:     {meta['train_accuracy'] * 100:.2f}%")
    print(f"Held-out Accuracy:     {meta['test_accuracy'] * 100:.2f}%")
    print("\nYou can now test real-time recognition via webcam:")
    print("  python -m src.predict_webcam")
    print("=" * 70 + "\n")

    return meta


def main():
    parser = argparse.ArgumentParser(description="Retrain FaceNet recognition model after staff enrollment.")
    parser.add_argument("--c", type=float, default=1.0, help="SVM regularization parameter C (default: 1.0).")
    parser.add_argument(
        "--test-size",
        type=float,
        default=0.20,
        help="Proportion of source samples for evaluation (default: 0.20).",
    )
    parser.add_argument(
        "--dataset-dir",
        type=Path,
        default=ORIGINAL_DATASET_DIR,
        help="Input folder of enrolled face images (default: dataset/original).",
    )
    args = parser.parse_args()

    run_full_retraining(c_param=args.c, test_size=args.test_size, dataset_dir=args.dataset_dir)


if __name__ == "__main__":
    main()

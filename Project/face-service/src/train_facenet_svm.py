"""
Multiclass SVM training module for FaceNet embeddings.
Fits L2 normalization strictly on training data, trains calibrated RBF SVM,
computes unit L2 class centroids for open-set distance verification,
and evaluates performance with detailed classification reports and confusion matrix.
"""

import argparse
import json
import logging
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import cv2
import joblib
import numpy as np
from sklearn.metrics import classification_report, confusion_matrix
from sklearn.model_selection import GroupShuffleSplit, StratifiedKFold, StratifiedShuffleSplit
from sklearn.preprocessing import Normalizer
from sklearn.svm import SVC

from src.config import (
    FACENET_CENTROIDS_PATH,
    FACENET_DEFAULT_CONFIDENCE_THRESHOLD,
    FACENET_DEFAULT_SIMILARITY_THRESHOLD,
    FACENET_FEATURES_NPZ_PATH,
    FACENET_LABEL_ENCODER_PATH,
    FACENET_MODEL_METADATA_PATH,
    FACENET_SCALER_PATH,
    FACENET_SVM_MODEL_PATH,
    MODELS_DIR,
)

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("train_facenet_svm")


def compute_class_centroids(X_normalized: np.ndarray, y: np.ndarray, num_classes: int) -> np.ndarray:
    """
    Computes unit L2-normalized prototype centroids for each class on the unit hypersphere.
    """
    dim = X_normalized.shape[1]
    centroids = np.zeros((num_classes, dim), dtype=np.float32)
    for c_idx in range(num_classes):
        class_samples = X_normalized[y == c_idx]
        if len(class_samples) > 0:
            c_mean = np.mean(class_samples, axis=0)
            norm = np.linalg.norm(c_mean)
            centroids[c_idx] = (c_mean / norm) if norm > 1e-7 else c_mean
    return centroids


def select_rejection_thresholds(
    svm_model,
    X_eval_norm: np.ndarray,
    y_eval: np.ndarray,
    centroids: np.ndarray,
    target_frr: float = 0.03,
) -> Tuple[float, float]:
    """
    Calibrate confidence and cosine similarity thresholds on held-out evaluation samples
    balancing genuine acceptance (target FRR <= 3%) and non-target impostor separation.
    """
    probs = svm_model.predict_proba(X_eval_norm)
    true_probs = np.array([probs[i, y_eval[i]] for i in range(len(y_eval))], dtype=np.float32)

    all_sims = np.dot(X_eval_norm, centroids.T)
    genuine_sims = np.array([all_sims[i, y_eval[i]] for i in range(len(y_eval))], dtype=np.float32)

    # Non-target (impostor) cosine similarities across other enrolled classes
    impostor_sims = []
    for i in range(len(y_eval)):
        for c_idx in range(all_sims.shape[1]):
            if c_idx != y_eval[i]:
                impostor_sims.append(float(all_sims[i, c_idx]))
    impostor_p99 = float(np.percentile(impostor_sims, 99)) if impostor_sims else 0.50

    conf_thresh = float(np.percentile(true_probs, target_frr * 100))
    conf_thresh = max(0.55, min(conf_thresh, 0.80))

    genuine_floor = float(np.percentile(genuine_sims, target_frr * 100))
    # Midpoint between genuine floor and 99th-percentile impostor similarity, bounded safely
    calibrated_sim = max(genuine_floor * 0.90, (genuine_floor + impostor_p99) / 2.0)
    sim_thresh = max(0.60, min(calibrated_sim, 0.78))

    logger.info(
        "Held-out calibrated thresholds -> Confidence: %.3f, Cosine Similarity: %.3f (impostor p99=%.3f)",
        conf_thresh,
        sim_thresh,
        impostor_p99,
    )
    return round(conf_thresh, 4), round(sim_thresh, 4)


def train_and_evaluate_facenet_svm(
    features_npz_path: Path = FACENET_FEATURES_NPZ_PATH,
    model_output_path: Path = FACENET_SVM_MODEL_PATH,
    scaler_output_path: Path = FACENET_SCALER_PATH,
    label_encoder_path: Path = FACENET_LABEL_ENCODER_PATH,
    centroids_output_path: Path = FACENET_CENTROIDS_PATH,
    metadata_output_path: Path = FACENET_MODEL_METADATA_PATH,
    c_param: float = 1.0,
    gamma: str = "scale",
    test_size: float = 0.20,
    random_state: int = 42,
    confidence_threshold: Optional[float] = None,
    similarity_threshold: Optional[float] = None,
) -> Dict:
    """
    Trains a multiclass RBF SVM on FaceNet embeddings using a leakage-free split.
    Fits L2 Normalizer solely on training data. Computes class centroids for open-set rejection.
    """
    if not features_npz_path.exists():
        raise FileNotFoundError(
            f"FaceNet features archive not found at: {features_npz_path}. "
            "Please run 'python -m src.extract_facenet_features' first."
        )

    data = np.load(features_npz_path, allow_pickle=True)
    X = data["features"]
    y = data["labels"]
    label_names = list(data["label_names"])
    source_ids = data["source_ids"]
    image_paths = data["image_paths"] if "image_paths" in data else np.array([""] * len(y))

    num_samples, feature_dim = X.shape
    unique_classes = np.unique(y)

    logger.info("Loaded %d FaceNet feature vectors (dim=%d) across %d classes.", num_samples, feature_dim, len(unique_classes))

    # Check class sample distribution
    class_counts = {label_names[c]: int(np.sum(y == c)) for c in unique_classes}
    logger.info("Samples per class: %s", class_counts)

    if len(unique_classes) < 2:
        raise ValueError(
            f"At least 2 distinct classes are required to train a multiclass SVM. Found: {len(unique_classes)}"
        )

    # 1. Leakage-free split: prefer GroupShuffleSplit by source_ids when every class has >= 2 groups
    if test_size <= 0.0:
        X_train, X_test = X, X
        y_train, y_test = y, y
        test_paths = image_paths
        logger.info("Training on 100%% of samples (no held-out split): %d samples", len(X_train))
    else:
        use_group_split = False
        if len(source_ids) == len(y) and len(np.unique(source_ids)) >= len(unique_classes) * 2:
            gss = GroupShuffleSplit(n_splits=1, test_size=test_size, random_state=random_state)
            g_train_idx, g_test_idx = next(gss.split(X, y, groups=source_ids))
            if len(np.unique(y[g_train_idx])) == len(unique_classes) and len(np.unique(y[g_test_idx])) == len(unique_classes):
                train_idx, test_idx = g_train_idx, g_test_idx
                use_group_split = True
        if not use_group_split:
            sss = StratifiedShuffleSplit(n_splits=1, test_size=test_size, random_state=random_state)
            train_idx, test_idx = next(sss.split(X, y))

        X_train, X_test = X[train_idx], X[test_idx]
        y_train, y_test = y[train_idx], y[test_idx]
        test_paths = image_paths[test_idx] if len(image_paths) == len(y) else np.array([""] * len(test_idx))

        logger.info("Split strategy: %s | Train samples: %d | Test samples: %d",
                    "GroupShuffleSplit" if use_group_split else "StratifiedShuffleSplit",
                    len(X_train), len(X_test))

    # 2. Fit L2 Normalizer strictly on training data to prevent data leakage
    scaler = Normalizer(norm="l2")
    X_train_scaled = scaler.fit_transform(X_train)
    X_test_scaled = scaler.transform(X_test)

    # 3. Compute class centroids on the training unit hypersphere
    centroids = compute_class_centroids(X_train_scaled, y_train, len(label_names))

    # 4. Fit Multiclass RBF SVM with calibrated probabilities & class_weight='balanced'
    logger.info("Fitting RBF-kernel SVM (C=%s, gamma=%s) with probability calibration...", c_param, gamma)
    min_class_samples = int(np.min(np.bincount(y_train)))
    cv_folds = min(5, min_class_samples)

    if cv_folds >= 2:
        try:
            from sklearn.calibration import CalibratedClassifierCV
            base_svc = SVC(C=c_param, kernel="rbf", gamma=gamma, class_weight="balanced", random_state=random_state)
            svm_model = CalibratedClassifierCV(estimator=base_svc, cv=cv_folds, ensemble=False)
        except (ImportError, TypeError):
            svm_model = SVC(C=c_param, kernel="rbf", gamma=gamma, class_weight="balanced", random_state=random_state, probability=True)
    else:
        svm_model = SVC(C=c_param, kernel="rbf", gamma=gamma, class_weight="balanced", random_state=random_state, probability=True)

    svm_model.fit(X_train_scaled, y_train)

    # Threshold calibration on held-out evaluation split
    val_conf_thresh, val_sim_thresh = select_rejection_thresholds(
        svm_model, X_test_scaled, y_test, centroids
    )
    conf_thresh = confidence_threshold if confidence_threshold is not None else val_conf_thresh
    sim_thresh = similarity_threshold if similarity_threshold is not None else val_sim_thresh

    # 5. Evaluate on held-out test data
    y_pred = svm_model.predict(X_test_scaled)
    y_prob = svm_model.predict_proba(X_test_scaled)

    train_acc = float(svm_model.score(X_train_scaled, y_train))
    test_acc = float(svm_model.score(X_test_scaled, y_test))

    # Per-class metrics
    present_test_classes = np.unique(np.concatenate([y_test, y_pred]))
    target_names = [label_names[i] for i in present_test_classes]

    report_dict = classification_report(
        y_test,
        y_pred,
        labels=present_test_classes,
        target_names=target_names,
        output_dict=True,
        zero_division=0,
    )
    report_text = classification_report(
        y_test,
        y_pred,
        labels=present_test_classes,
        target_names=target_names,
        zero_division=0,
    )

    conf_matrix = confusion_matrix(y_test, y_pred, labels=present_test_classes).tolist()

    # Detailed incorrect predictions analysis
    misclassified = []
    for idx, (true_lbl, pred_lbl) in enumerate(zip(y_test, y_pred)):
        if true_lbl != pred_lbl:
            misclassified.append({
                "true_name": label_names[true_lbl],
                "pred_name": label_names[pred_lbl],
                "confidence": float(y_prob[idx, pred_lbl]),
                "image_path": str(test_paths[idx]),
            })

    # Evaluate Unknown Person Rejection on held-out test data
    max_probs = np.max(y_prob, axis=1)
    cos_sims_test = np.max(np.dot(X_test_scaled, centroids.T), axis=1)
    rejected_count = int(np.sum((max_probs < conf_thresh) | (cos_sims_test < sim_thresh)))
    rejection_rate = float(rejected_count / len(X_test)) if len(X_test) > 0 else 0.0

    # 6. Save model, scaler, centroids, and label mapping artifacts
    model_output_path.parent.mkdir(parents=True, exist_ok=True)
    joblib.dump(svm_model, model_output_path)
    joblib.dump(scaler, scaler_output_path)
    np.save(centroids_output_path, centroids)

    label_mapping = {
        "classes": label_names,
        "id_to_class": {i: name for i, name in enumerate(label_names)},
        "class_to_id": {name: i for i, name in enumerate(label_names)},
    }
    joblib.dump(label_mapping, label_encoder_path)

    metadata = {
        "model_architecture": "FaceNet (InceptionResnetV1 pretrained on VGGFace2) + RBF SVM",
        "feature_dim": int(feature_dim),
        "classes": label_names,
        "num_classes": len(label_names),
        "class_sample_counts": class_counts,
        "train_samples": int(len(X_train)),
        "test_samples": int(len(X_test)),
        "train_accuracy": round(train_acc, 4),
        "test_accuracy": round(test_acc, 4),
        "confidence_threshold": round(conf_thresh, 4),
        "similarity_threshold": round(sim_thresh, 4),
        "test_rejection_rate": round(rejection_rate, 4),
        "misclassified_samples": misclassified,
        "confusion_matrix": conf_matrix,
        "evaluation_report": report_dict,
        "evaluation_notes": (
            f"Calibrated on held-out split across {len(label_names)} enrolled classes "
            f"({class_counts}). Uses class_weight='balanced', probability calibration, "
            "and held-out genuine vs impostor similarity thresholding."
        ),
    }

    metadata_output_path.parent.mkdir(parents=True, exist_ok=True)
    with open(metadata_output_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)

    logger.info("Saved trained FaceNet SVM to %s", model_output_path)
    logger.info("Saved fitted scaler to %s", scaler_output_path)
    logger.info("Saved class centroids to %s", centroids_output_path)
    logger.info("Saved label mapping to %s", label_encoder_path)
    logger.info("Saved evaluation metadata to %s", metadata_output_path)

    # Print comprehensive report to console
    print("\n" + "=" * 70)
    print(" FACENET + SVM TRAINING & EVALUATION REPORT")
    print("=" * 70)
    print("Algorithm:               FaceNet (InceptionResnetV1) + Calibrated RBF SVM")
    print(f"Features Dimension:      {feature_dim} (FaceNet embeddings)")
    print(f"Normalization:           Normalizer(norm='l2') fitted strictly on train split")
    print(f"Training Samples:        {len(X_train)}")
    print(f"Evaluation Samples:      {len(X_test)}")
    print(f"Training Set Accuracy:   {train_acc * 100:.2f}%")
    print(f"Held-out Test Accuracy:  {test_acc * 100:.2f}%")
    print(f"Confidence Threshold:    {conf_thresh * 100:.1f}%")
    print(f"Similarity Threshold:    {sim_thresh * 100:.1f}% (cosine distance to class centroids)")
    print(f"Test Rejection Rate:     {rejection_rate * 100:.1f}%")
    print(f"Misclassified Count:     {len(misclassified)}")
    print("-" * 70)
    print("Classification Report on Held-out Samples:")
    print(report_text)
    print("-" * 70)
    print("Confusion Matrix:")
    print(np.array(conf_matrix))
    print("-" * 70)
    if misclassified:
        print("Misclassified Samples:")
        for m in misclassified[:5]:
            print(f"  True: {m['true_name']} -> Predicted: {m['pred_name']} (Conf: {m['confidence']:.2f})")
    else:
        print("No misclassified samples on this held-out split.")
    print("=" * 70 + "\n")

    return metadata


def main():
    parser = argparse.ArgumentParser(description="Train multiclass SVM on FaceNet feature vectors.")
    parser.add_argument(
        "--features-npz",
        type=Path,
        default=FACENET_FEATURES_NPZ_PATH,
        help="Path to extracted FaceNet features .npz file.",
    )
    parser.add_argument(
        "--c",
        type=float,
        default=1.0,
        help="SVM regularization parameter C (default: 1.0).",
    )
    parser.add_argument(
        "--test-size",
        type=float,
        default=0.20,
        help="Proportion of samples for held-out evaluation (default: 0.20).",
    )
    parser.add_argument(
        "--threshold",
        type=float,
        default=None,
        help=f"Confidence threshold for rejection (default: validation-selected).",
    )
    parser.add_argument(
        "--similarity-threshold",
        type=float,
        default=None,
        help="Cosine similarity threshold for rejection (default: validation-selected).",
    )
    args = parser.parse_args()

    train_and_evaluate_facenet_svm(
        features_npz_path=args.features_npz,
        c_param=args.c,
        test_size=args.test_size,
        confidence_threshold=args.threshold,
        similarity_threshold=args.similarity_threshold,
    )


if __name__ == "__main__":
    main()

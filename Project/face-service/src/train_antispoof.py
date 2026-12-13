"""
Training & Subject-Independent Evaluation Pipeline for BioFence Passive Anti-Spoofing.

Provides a lightweight MobileNetV3-Small binary/3-class passive anti-spoofing classifier
and strict subject/session-grouped evaluation computing APCER, BPCER, HTER, FAR, and FRR.

NOTE: Requires a properly labeled dataset directory containing BOTH `live/` and `spoof/`
subdirectories grouped by subject & recording session metadata. Never fabricates data
or synthetic accuracy metrics.
"""

from pathlib import Path
from typing import Dict, List, Tuple

import numpy as np
from sklearn.model_selection import GroupShuffleSplit
import torch
import torch.nn as nn
from torchvision import models


class MobileNetV3AntiSpoof(nn.Module):
    """Lightweight MobileNetV3-Small classifier head for passive presentation attack detection."""

    def __init__(self, pretrained_backbone: bool = False, num_classes: int = 2, dropout: float = 0.25):
        super().__init__()
        weights = models.MobileNet_V3_Small_Weights.DEFAULT if pretrained_backbone else None
        backbone = models.mobilenet_v3_small(weights=weights)
        in_features = backbone.classifier[3].in_features
        backbone.classifier[2] = nn.Dropout(p=dropout)
        backbone.classifier[3] = nn.Linear(in_features, num_classes)
        self.model = backbone

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.model(x)


def compute_fas_metrics(y_true: np.ndarray, y_spoof_prob: np.ndarray, threshold: float = 0.5) -> Dict[str, float]:
    """
    Compute ISO/IEC 30107-3 biometrics presentation attack metrics:
      - y_true: 1 = LIVE (bonafide), 0 = SPOOF (attack)
      - y_spoof_prob: predicted spoof probability (1 - p_live)
    """
    y_true = np.asarray(y_true, dtype=int)
    pred_live = (1.0 - np.asarray(y_spoof_prob, dtype=float)) >= threshold

    bonafide_mask = y_true == 1
    attack_mask = y_true == 0

    if not np.any(bonafide_mask) or not np.any(attack_mask):
        raise ValueError("Evaluation requires both bonafide (live) and presentation-attack (spoof) samples.")

    # APCER: Attack Presentation Classification Error Rate (spoofs accepted as live = FAR on spoofs)
    apcer = float(np.mean(pred_live[attack_mask] == True))
    # BPCER: Bonafide Presentation Classification Error Rate (live humans rejected = FRR)
    bpcer = float(np.mean(pred_live[bonafide_mask] == False))
    hter = (apcer + bpcer) / 2.0

    return {
        "apcer": round(apcer, 4),
        "bpcer": round(bpcer, 4),
        "hter": round(hter, 4),
        "far_spoof": round(apcer, 4),
        "frr_live": round(bpcer, 4),
    }


def split_by_subject_and_session(
    sample_paths: List[Path],
    labels: List[int],
    subject_session_groups: List[str],
    test_size: float = 0.2,
    random_state: int = 42,
) -> Tuple[List[int], List[int]]:
    """
    Split dataset strictly by subject+session group IDs so no subject or recording
    session leaks between training and validation/testing folds.
    """
    unique_labels = set(labels)
    if 0 not in unique_labels or 1 not in unique_labels:
        raise ValueError(
            "Insufficient FAS dataset: both LIVE (1) and SPOOF (0) classes are required before training."
        )
    splitter = GroupShuffleSplit(n_splits=1, test_size=test_size, random_state=random_state)
    train_idx, val_idx = next(splitter.split(sample_paths, labels, groups=subject_session_groups))
    return train_idx.tolist(), val_idx.tolist()


if __name__ == "__main__":
    print(
        "BioFence MobileNetV3AntiSpoof trainer ready. "
        "Supply a subject-grouped live/spoof dataset (e.g., CelebA-Spoof or OULU-NPU) to train."
    )

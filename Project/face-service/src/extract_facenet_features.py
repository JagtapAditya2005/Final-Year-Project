"""
FaceNet feature extraction module using pretrained InceptionResnetV1 (VGGFace2).
Extracts 512-dimensional face embeddings from face images in dataset/original/,
saving feature arrays, identity labels, source identifiers, and preprocessing configuration.
"""

import argparse
import json
import logging
from pathlib import Path
import re
from typing import Dict, List, Optional, Tuple

import cv2
import numpy as np

from src.config import (
    CROP_MARGIN,
    FACENET_FEATURE_CONFIG_PATH,
    FACENET_FEATURES_NPZ_PATH,
    FACENET_INPUT_SIZE,
    FACENET_PRETRAINED_DATASET,
    MODELS_DIR,
    ORIGINAL_DATASET_DIR,
    SUPPORTED_IMAGE_EXTENSIONS,
    TARGET_CROP_SIZE,
)
from src.utils import (
    FaceNetFeatureExtractor,
    MediaPipeFaceDetector,
    load_image_bgr,
)

logging.basicConfig(
    level=logging.INFO,
    format="[%(asctime)s] %(levelname)s: %(message)s",
    datefmt="%H:%M:%S",
)
logger = logging.getLogger("extract_facenet_features")


def parse_session_and_source_id(img_path: Path, person_name: str) -> str:
    """
    Extracts capture session identifier from filename if present (e.g., 20261016_125213),
    otherwise falls back to stem.
    """
    stem = img_path.stem
    match = re.search(r"(\d{8}_\d{6})", stem)
    if match:
        session_id = match.group(1)
        return f"{person_name}_{session_id}_{stem}"
    return f"{person_name}_{stem}"


def extract_all_facenet_features(
    dataset_dir: Path = ORIGINAL_DATASET_DIR,
    output_npz: Path = FACENET_FEATURES_NPZ_PATH,
    config_path: Path = FACENET_FEATURE_CONFIG_PATH,
    pretrained: str = FACENET_PRETRAINED_DATASET,
    device: Optional[str] = None,
) -> Tuple[np.ndarray, np.ndarray, List[str], List[str]]:
    """
    Loads all face images from dataset/original/, extracts FaceNet embeddings with InceptionResnetV1,
    and saves feature vectors, labels, and preprocessing metadata.
    """
    if not dataset_dir.exists():
        raise FileNotFoundError(f"Dataset directory not found: {dataset_dir}")

    # Load previously cached features to accelerate retraining
    cached_features: Dict[str, np.ndarray] = {}
    if output_npz.exists():
        try:
            prev_data = np.load(output_npz, allow_pickle=True)
            if "image_paths" in prev_data and "features" in prev_data:
                for p_str, feat_vec in zip(prev_data["image_paths"], prev_data["features"]):
                    cached_features[str(p_str)] = feat_vec
                    cached_features[Path(p_str).name] = feat_vec
            logger.info("Found %d pre-cached FaceNet embeddings in %s", len(cached_features) // 2, output_npz.name)
        except Exception as exc:
            logger.warning("Could not read previous feature cache: %s", exc)

    extractor: Optional[FaceNetFeatureExtractor] = None
    embedding_dim = 512
    detector: Optional[MediaPipeFaceDetector] = None

    identity_dirs = [
        d for d in sorted(dataset_dir.iterdir(), key=lambda d: d.name)
        if d.is_dir() and not d.name.startswith(".")
    ]

    if not identity_dirs:
        raise ValueError(f"No identity subfolders found in {dataset_dir}")

    label_names = [d.name for d in identity_dirs]
    label_to_id = {name: idx for idx, name in enumerate(label_names)}

    feature_list = []
    labels_list = []
    source_ids_list = []
    image_paths_list = []

    total_images_processed = 0

    try:
        for p_dir in identity_dirs:
            person_name = p_dir.name
            person_label = label_to_id[person_name]

            image_files = [
                f for f in sorted(p_dir.iterdir())
                if f.is_file() and f.suffix.lower() in SUPPORTED_IMAGE_EXTENSIONS
            ]

            logger.info("Processing FaceNet embeddings for '%s' (%d images)...", person_name, len(image_files))

            for img_path in image_files:
                # 1. Check if cached
                cached_vec = cached_features.get(str(img_path))
                if cached_vec is None:
                    cached_vec = cached_features.get(img_path.name)
                if cached_vec is not None:
                    feat = cached_vec
                else:
                    img_bgr = load_image_bgr(img_path)
                    if img_bgr is None:
                        continue

                    # Prepare 160x160 face image
                    face_bgr = img_bgr
                    if img_bgr.shape[0] != TARGET_CROP_SIZE[1] or img_bgr.shape[1] != TARGET_CROP_SIZE[0]:
                        if detector is None:
                            detector = MediaPipeFaceDetector()
                        dets = detector.detect_faces(img_bgr)
                        if dets:
                            c_res = detector.crop_face_with_margin(
                                img_bgr, dets[0]["box"], margin=CROP_MARGIN, target_size=TARGET_CROP_SIZE
                            )
                            if c_res:
                                face_bgr = c_res[0]
                            else:
                                face_bgr = cv2.resize(img_bgr, TARGET_CROP_SIZE, interpolation=cv2.INTER_AREA)
                        else:
                            face_bgr = cv2.resize(img_bgr, TARGET_CROP_SIZE, interpolation=cv2.INTER_AREA)

                    if extractor is None:
                        extractor = FaceNetFeatureExtractor(pretrained=pretrained, device=device)
                        embedding_dim = extractor.embedding_dimension

                    try:
                        feat = extractor.extract_features(face_bgr)
                    except Exception as exc:
                        logger.error("Failed to extract FaceNet features from %s: %s", img_path.name, exc)
                        continue

                source_id = parse_session_and_source_id(img_path, person_name)
                feature_list.append(feat)
                labels_list.append(person_label)
                source_ids_list.append(source_id)
                image_paths_list.append(str(img_path))
                total_images_processed += 1
    finally:
        if detector is not None:
            detector.close()

    if not feature_list:
        raise ValueError(f"No features were extracted. Verify that {dataset_dir} contains valid images.")

    features_array = np.vstack(feature_list).astype(np.float32)
    labels_array = np.array(labels_list, dtype=np.int64)
    source_ids_array = np.array(source_ids_list, dtype=str)
    label_names_array = np.array(label_names, dtype=str)

    # Save features and labels to compressed npz archive
    output_npz.parent.mkdir(parents=True, exist_ok=True)
    np.savez_compressed(
        output_npz,
        features=features_array,
        labels=labels_array,
        label_names=label_names_array,
        source_ids=source_ids_array,
        image_paths=np.array(image_paths_list, dtype=str),
    )

    logger.info(
        "Saved %d FaceNet feature vectors (dim=%d) to %s",
        features_array.shape[0],
        features_array.shape[1],
        output_npz,
    )

    # Save preprocessing configuration to ensure exact reproducibility in inference
    config = {
        "model_architecture": f"InceptionResnetV1 (FaceNet, pretrained={pretrained})",
        "pretrained_dataset": pretrained,
        "feature_dimension": int(embedding_dim),
        "facenet_input_size": list(FACENET_INPUT_SIZE),
        "crop_size": list(TARGET_CROP_SIZE),
        "normalization": "fixed_image_standardization ((x - 127.5) / 128.0)",
        "color_format": "RGB",
        "num_classes": len(label_names),
        "classes": label_names,
    }

    config_path.parent.mkdir(parents=True, exist_ok=True)
    with open(config_path, "w", encoding="utf-8") as f:
        json.dump(config, f, indent=2)

    logger.info("Saved FaceNet feature extraction config to %s", config_path)

    return features_array, labels_array, label_names, source_ids_list


def main():
    parser = argparse.ArgumentParser(description="Extract FaceNet (InceptionResnetV1) feature embeddings.")
    parser.add_argument(
        "--dataset-dir",
        type=Path,
        default=ORIGINAL_DATASET_DIR,
        help="Input folder of enrolled face images (default: dataset/original).",
    )
    parser.add_argument(
        "--output-npz",
        type=Path,
        default=FACENET_FEATURES_NPZ_PATH,
        help="Output .npz file for feature arrays.",
    )
    parser.add_argument(
        "--config-path",
        type=Path,
        default=FACENET_FEATURE_CONFIG_PATH,
        help="Output JSON file for preprocessing configuration.",
    )
    parser.add_argument(
        "--pretrained",
        type=str,
        default=FACENET_PRETRAINED_DATASET,
        help="Pretrained weights dataset ('vggface2' or 'casia-webface').",
    )
    parser.add_argument(
        "--device",
        type=str,
        default=None,
        help="Computation device ('cpu' or 'cuda').",
    )
    args = parser.parse_args()

    feats, labels, classes, sources = extract_all_facenet_features(
        dataset_dir=args.dataset_dir,
        output_npz=args.output_npz,
        config_path=args.config_path,
        pretrained=args.pretrained,
        device=args.device,
    )

    print("\n" + "=" * 60)
    print(" FACENET FEATURE EXTRACTION COMPLETE")
    print("=" * 60)
    print(f"Total Samples Extracted: {feats.shape[0]}")
    print(f"Feature Vector Dimension: {feats.shape[1]}")
    print(f"Classes Found:           {classes}")
    print(f"Saved Features Path:     {args.output_npz}")
    print(f"Saved Config Path:       {args.config_path}")
    print("=" * 60 + "\n")


if __name__ == "__main__":
    main()

"""
Global configuration constants and paths for the Face-Name Prediction System.
"""

import os
from pathlib import Path

# Base Paths
PROJECT_ROOT = Path(__file__).resolve().parent.parent

try:
    from dotenv import load_dotenv
    for env_candidate in (
        PROJECT_ROOT / ".env",
        PROJECT_ROOT.parent / "backend" / ".env",
        PROJECT_ROOT.parent / ".env",
    ):
        if env_candidate.exists():
            load_dotenv(env_candidate, override=False)
except ImportError:
    pass

DATASET_DIR = PROJECT_ROOT / "dataset"
ORIGINAL_DATASET_DIR = DATASET_DIR / "original"
EMPLOYEES_DATASET_DIR = Path(os.environ.get("EMPLOYEES_DATASET_DIR", str(DATASET_DIR / "employees")))
MODELS_DIR = PROJECT_ROOT / "models"

# Microservice Server Config
API_HOST = os.getenv("API_HOST", "127.0.0.1")
API_PORT = int(os.getenv("API_PORT", "8000"))

# MediaPipe Face Detection
# Official Google MediaPipe BlazeFace short-range tflite model (~229 KB)
BLAZEFACE_MODEL_URL = (
    "https://storage.googleapis.com/mediapipe-models/face_detector/"
    "blaze_face_short_range/float16/latest/blaze_face_short_range.tflite"
)
BLAZEFACE_MODEL_PATH = MODELS_DIR / "blaze_face_short_range.tflite"
DETECTION_CONFIDENCE_THRESHOLD = float(os.getenv("DETECTION_CONFIDENCE_THRESHOLD", "0.50"))

# Face Cropping Settings
CROP_MARGIN = float(os.getenv("CROP_MARGIN", "0.20"))  # 20% margin around bounding box to capture full face contour
TARGET_CROP_SIZE = (160, 160)  # Width, Height in pixels

# Pretrained CNN Feature Extractor (MobileNetV3-Small)
CNN_MODEL_NAME = "mobilenet_v3_small"
CNN_INPUT_SIZE = (224, 224)  # Width, Height for CNN input
IMAGENET_MEAN = [0.485, 0.456, 0.406]
IMAGENET_STD = [0.229, 0.224, 0.225]
FEATURE_DIMENSION = 1024  # Output dim from MobileNetV3-Small classifier projection head

# Saved Model & Feature Artifacts
FEATURES_NPZ_PATH = MODELS_DIR / "extracted_features.npz"
FEATURE_CONFIG_PATH = MODELS_DIR / "feature_config.json"
SVM_MODEL_PATH = MODELS_DIR / "svm_model.joblib"
SCALER_PATH = MODELS_DIR / "scaler.joblib"
LABEL_ENCODER_PATH = MODELS_DIR / "label_encoder.joblib"
CENTROIDS_PATH = MODELS_DIR / "class_centroids.npy"
MODEL_METADATA_PATH = MODELS_DIR / "model_metadata.json"

# Supported image formats
SUPPORTED_IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}

# Automatic Face Enrollment Settings
ENROLLMENT_TARGET_IMAGES = 100
ENROLLMENT_METADATA_PATH = DATASET_DIR / "enrollment_metadata.json"
ENROLLMENT_MIN_BRIGHTNESS = 40.0    # Reject if face region average brightness < 40
ENROLLMENT_MAX_BRIGHTNESS = 225.0   # Reject if face region average brightness > 225
ENROLLMENT_BLUR_THRESHOLD = 50.0    # Reject if Laplacian variance < 50 (severe blur)
ENROLLMENT_MIN_FACE_SIZE = 70       # Reject if face box width/height < 70px in frame
ENROLLMENT_MIN_HAMMING_DIST = 5     # Minimum dHash bits difference to skip near-duplicates
ENROLLMENT_COOLDOWN_SEC = 0.12      # Minimum time between captured frames

# Classification & Live Webcam Inference
DEFAULT_CONFIDENCE_THRESHOLD = 0.60  # Probability threshold to accept known identity
DEFAULT_SIMILARITY_THRESHOLD = 0.65  # Cosine similarity threshold for open-set unknown rejection
SMOOTHING_WINDOW_SIZE = 5  # Moving average window across video frames
CAMERA_INDEX = 0
BOX_COLOR_BGR = (255, 0, 0)  # Pure Blue bounding box (BGR format)
BOX_THICKNESS = 2
TEXT_COLOR_BGR = (255, 255, 255)  # White text on filled banner
TEXT_BG_COLOR_BGR = (255, 0, 0)   # Blue banner background

# Pretrained FaceNet (InceptionResnetV1) Configuration
FACENET_PRETRAINED_DATASET = "vggface2"  # or 'casia-webface'
FACENET_INPUT_SIZE = (160, 160)  # Width, Height for FaceNet input
FACENET_FEATURES_NPZ_PATH = MODELS_DIR / "facenet_features.npz"
FACENET_FEATURE_CONFIG_PATH = MODELS_DIR / "facenet_feature_config.json"
FACENET_SVM_MODEL_PATH = MODELS_DIR / "staff_facenet_svm.joblib"
FACENET_SCALER_PATH = MODELS_DIR / "facenet_scaler.joblib"
FACENET_LABEL_ENCODER_PATH = MODELS_DIR / "facenet_label_encoder.joblib"
FACENET_CENTROIDS_PATH = MODELS_DIR / "facenet_class_centroids.npy"
FACENET_MODEL_METADATA_PATH = MODELS_DIR / "facenet_model_metadata.json"
FACENET_DEFAULT_CONFIDENCE_THRESHOLD = float(os.getenv("FACENET_CONFIDENCE_THRESHOLD", "0.60"))
FACENET_DEFAULT_SIMILARITY_THRESHOLD = float(os.getenv("FACENET_SIMILARITY_THRESHOLD", "0.55"))

# Passive CNN Anti-Spoofing Configuration (MiniFASNetV2 + MiniFASNetV1SE, Apache-2.0)
ANTISPOOF_MODELS_DIR = MODELS_DIR / "antispoof"
ANTISPOOF_V2_PATH = Path(os.getenv("ANTISPOOF_V2_PATH", str(ANTISPOOF_MODELS_DIR / "2.7_80x80_MiniFASNetV2.pth")))
ANTISPOOF_V1SE_PATH = Path(os.getenv("ANTISPOOF_V1SE_PATH", str(ANTISPOOF_MODELS_DIR / "4_0_0_80x80_MiniFASNetV1SE.pth")))
ANTISPOOF_LIVE_THRESHOLD = float(os.getenv("ANTISPOOF_LIVE_THRESHOLD", "0.55"))
ANTISPOOF_SPOOF_THRESHOLD = float(os.getenv("ANTISPOOF_SPOOF_THRESHOLD", "0.35"))
ANTISPOOF_FRAME_LIVE_RATIO = float(os.getenv("ANTISPOOF_FRAME_LIVE_RATIO", "0.60"))
ANTISPOOF_UNCERTAIN_STD_MAX = float(os.getenv("ANTISPOOF_UNCERTAIN_STD_MAX", "0.28"))
MIN_FACE_SIZE_PX = int(os.getenv("MIN_FACE_SIZE_PX", "55"))

# Staff Biometric Attendance & Face Recognition System (FaceNet Pipeline)

A high-performance, real-time face recognition and biometric verification system built for the **"Staff Biometric and Geofencing Based Attendance System."**

Powered by **FaceNet (InceptionResnetV1 pretrained on VGGFace2)** + **Google MediaPipe BlazeFace** + **Multiclass Calibrated RBF SVM** with dual-gate open-set unknown person rejection.

---

## 1. System Architecture

```text
Webcam Live Frame 
      │
      ▼
MediaPipe BlazeFace Face Detection ──(No face)──► Display "Faces: 0 (No face detected)"
      │
      ▼ (Face detected)
Face Cropping (160×160 with 20% margin)
      │
      ▼
Pretrained FaceNet (InceptionResnetV1 on VGGFace2) Feature Extraction (512-dim embedding)
      │
      ▼
Dual-Gate Biometric Verification:
  ├─ Gate 1: Calibrated RBF SVM Identity Probability (≥ 60%)
  └─ Gate 2: Unit-Hypersphere Class Centroid Cosine Similarity (≥ 0.65)
      │
      ├─► PASSED: Display Enrolled Staff Name & Confidence (Blue Bounding Box)
      └─► FAILED / UNKNOWN: Display "Face detected — identity not verified" (Amber/Red Alert Box)
```

---

## 2. Directory Structure

```text
face-service/
├── dataset/
│   ├── original/                         # 160x160 face crops captured directly during enrollment
│   │   ├── Aditya/                       # Enrolled staff face images
│   │   ├── Dnyaneshwar/                  # Enrolled staff face images
│   │   ├── HOD_Mam/                      # Enrolled staff face images
│   │   ├── Principal_Sir/                # Enrolled staff face images
│   │   ├── Sanket/                       # Enrolled staff face images
│   │   ├── Sujay/                        # Enrolled staff face images
│   │   └── Tejas/                        # Enrolled staff face images
│   └── enrollment_metadata.json          # Staff IDs, timestamps, and file records
├── models/                               # Active FaceNet model weights and artifacts
│   ├── blaze_face_short_range.tflite     # Google MediaPipe BlazeFace face detector (~229 KB)
│   ├── face_landmarker.task              # Google MediaPipe FaceLandmarker for liveness
│   ├── facenet_class_centroids.npy       # 512-dim unit L2 centroids for distance rejection
│   ├── facenet_feature_config.json       # FaceNet preprocessing configuration
│   ├── facenet_features.npz              # 512-dim FaceNet embeddings & source metadata
│   ├── facenet_label_encoder.joblib      # FaceNet label mapping
│   ├── facenet_model_metadata.json       # FaceNet evaluation metrics and confusion matrix
│   ├── facenet_scaler.joblib             # FaceNet L2 Normalizer
│   └── staff_facenet_svm.joblib          # FaceNet Calibrated RBF-kernel SVM classifier
├── src/
│   ├── __init__.py
│   ├── api.py                            # FastAPI biometric microservice (port 8000)
│   ├── service_api.py                    # FastAPI liveness & embedding microservice (port 8001)
│   ├── liveness.py                       # Active/passive liveness & 3D parallax analyzer
│   ├── config.py                         # Global paths, thresholds, and hyperparameters
│   ├── enroll_face.py                    # Automatic webcam enrollment with quality validation
│   ├── extract_facenet_features.py       # 512-dim FaceNet feature extraction
│   ├── predict_webcam.py                 # Live webcam recognition (FaceNet + MediaPipe) [PRIMARY]
│   ├── predict_webcam_facenet.py         # Live webcam recognition alias (FaceNet + MediaPipe)
│   ├── retrain_model.py                  # Automated 3-step FaceNet retraining orchestrator
│   ├── train_facenet_svm.py              # FaceNet SVM training & centroid computation
│   ├── utils.py                          # MediaPipe detector, FaceNet extractor, smoother, annotations
│   └── validate_dataset.py               # Quality, format, and face detection sanity checker
├── tests/
│   ├── __init__.py
│   ├── test_pipeline.py                  # Unit and integration tests (FaceNet & common utilities)
│   ├── test_facenet_pipeline.py          # Unit and integration tests (FaceNet & FastAPI)
│   ├── test_service_api.py               # Unit and integration tests (Liveness & Service API)
│   └── test_unknown_face.jpg             # Held-out unenrolled face image for rejection diagnostics
├── requirements.txt                      # Python dependencies
└── README.md
```

---

## 3. PowerShell Commands for Presentation

### Step A: Activate Virtual Environment
Open PowerShell in the project directory:
```powershell
.\.venv\Scripts\Activate.ps1
```

### Step B: Launch Real-Time Webcam Face Recognition
To demonstrate real-time face detection and enrolled identity recognition:
```powershell
python -m src.predict_webcam
```
*(Alternatively: `python -m src.predict_webcam_facenet`)*

- **Controls**: Press **`Q`** or **`ESC`** on the video window to cleanly close the webcam.
- **Visual Display**:
  - Enrolled staff member: **Blue bounding box** with `{Name} ({Confidence}%)`.
  - Unenrolled / unfamiliar face: **Amber/Red bounding box** with `Face detected — identity not verified`.
  - No face in view: **HUD overlay** showing `Faces: 0 (No face detected)`.

### Step C: Optional - Retrain FaceNet Model
To demonstrate retraining after new staff enrollment:
```powershell
python -m src.retrain_model
```

### Step D: Optional - Run Automated Tests
Executes the full test suite (24 automated unit and integration tests):
```powershell
pytest
```

---

## 4. Evaluated FaceNet Benchmark Results

Evaluated on 550 genuine enrolled images across 4 staff members (*Aditya*, *Dnyaneshwar*, *Sarthak*, *Sujay*) using an 80/20 train/test split:

| Metric | FaceNet (InceptionResnetV1) + SVM |
| :--- | :--- |
| **Backbone Architecture** | InceptionResnetV1 (pretrained on VGGFace2) |
| **Embedding Dimension** | 512 dimensions (compact metric embeddings) |
| **Face Detector** | Google MediaPipe BlazeFace short-range TFLite (~229 KB) |
| **Input Resolution** | 160×160 pixels with 20% margin |
| **Training Accuracy** | 100.00% |
| **Held-out Test Accuracy** | 100.00% |
| **Macro F1-Score** | 1.0000 |
| **Mean Cosine Sim (Genuine Enrolled)** | 0.8371 (tight cluster on unit hypersphere) |
| **Open-Set Rejection (Unknown Face)** | **Strongly Rejected (Cosine Sim = -0.1616 < 0.65 threshold)** |

---

## 5. Technical Highlights

- **Face Detector**: Google MediaPipe BlazeFace short-range TFLite model (~229 KB).
- **Face Crop**: 160×160 pixels with 20% margin to capture full facial contour and chin boundaries.
- **Normalization**: Fixed image standardization `(x - 127.5) / 128.0` for FaceNet; L2 unit hypersphere normalization strictly fit on training data.
- **Dual-Gate Open-Set Rejection**: Rejects faces when calibrated SVM probability $< 0.60$ OR maximum cosine similarity to enrolled class centroids $< 0.65$.
- **Temporal Prediction Smoothing**: 5-frame rolling window with instant decisive switching to prevent flicker while eliminating sticky identity lag.

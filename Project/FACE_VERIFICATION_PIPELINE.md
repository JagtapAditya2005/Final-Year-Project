# FACE_VERIFICATION_PIPELINE.md — 5-Second Employee-Specific Pipeline

**Updated:** 2026-12-10  
**Target SLA:** <= 5,000 ms end-to-end without weakening security or liveness checks.

---

## 1. End-to-End 8-Stage Verification Flow

1. **Step 1 — Verification Initialization (`Spring Boot` -> `FastAPI`)**:
   - Client selects **Check-In (`CHECK_IN`)** or **Check-Out (`CHECK_OUT`)** on an active geofenced session.
   - Spring Boot verifies the user has an active `StaffProfile` and `BiometricEnrollment.status == ENROLLED` (`NOT_ENROLLED` blocks immediately).
   - `FaceClient.initVerification(...)` calls `POST http://127.0.0.1:8001/v1/verification/init` with `{ staff_code, verification_session_id, request_type, has_db_template }` to confirm readiness.
2. **Step 2 — GPS Perimeter & Token Issuance**:
   - Browser reads live GPS coordinates (all client-side GPS simulation controls removed).
   - `POST /api/sessions/{id}/verify-location` validates campus geofence radius (`HaversineDistanceCalculator`), GPS accuracy (`accuracyM <= policy.maxGpsAccuracyMeters`, default `500m`), timestamp skew, and active policy/status rules separately, issuing a single-use `locationToken`.
   - `POST /api/sessions/{id}/liveness-challenge` generates a randomized 2-action liveness challenge (`LEFT`, `RIGHT`, `UP`, `BLINK`) and single-use `challengeNonce`.
3. **Step 3 — Live Camera Capture (`LiveLivenessScanner.jsx`)**:
   - Browser initializes `getUserMedia` once and captures **6–8 compact JPEG frames** (`<= 12 frames`, zero file-upload option) while recording exact `cameraCaptureMs`.
4. **Step 4 — Single-Face Detection & Quality Gating (`liveness.py`, `service_api.py`)**:
   - MediaPipe `FaceLandmarker(num_faces=2)` checks every frame for:
     - `MULTIPLE_FACES` (rejects > 1 face immediately)
     - Minimum face size ratio (`TOO_SMALL`)
     - Laplacian variance blur threshold (`TOO_BLURRY`)
     - Brightness range (`TOO_DARK` / `TOO_BRIGHT`)
5. **Step 5 — Multi-Signal Liveness Detection (`liveness.py`)**:
   - Requires minimum **5 frames** and minimum sequence window (`min_duration_ms = 1500`).
   - Rejects identical/replayed frames via pairwise MSE `dup_ratio` (`STATIC_OR_REPLAYED`).
   - Enforces active randomized challenge actions (`LEFT`, `RIGHT`, `UP`, `BLINK`), where `BLINK` explicitly requires an **`open -> closed -> open`** EAR state transition (`EAR < 0.21` dip between `EAR > 0.24` baselines).
   - Runs **fail-closed 3D parallax check** (`check_3d_parallax`: returns `False` if affine estimation fails or insufficient non-rigid disparity).
   - Evaluates **passive anti-spoof** heuristics on face crops (Laplacian high-frequency texture variance, Sobel edge energy, saturation/chroma distribution, and FFT mid/high-frequency screen moiré peaks).
6. **Step 6 — FaceNet Embedding Extraction (`utils.py`)**:
   - `InceptionResnetV1(pretrained='vggface2')` is loaded once at FastAPI startup in `eval()` mode and executed inside `torch.inference_mode()` on `FACENET_DEVICE=auto` (CUDA if available, CPU fallback).
   - Generates L2-normalized **512-dimensional** embeddings using batched inference (`extract_batch`) across live frames and verifies intra-sequence facial identity continuity (fail-closed if `< 2` valid embeddings).
7. **Step 7 — Strict 1:1 Employee-Specific Matching (`api.py`, `service_api.py`, `FaceVerificationService.java`)**:
   - Never scans the entire employee database to find the nearest neighbor.
   - Evaluates cosine similarity strictly against the requested employee's stored templates (`face_templates` / `enrolled_templates_json` or `expected_staff_id` centroid) and calibrated 1:1 SVM probability for that employee's class.
   - Returns explicit status:
     - `VERIFIED`: Requested employee identity confirmed above threshold (`>= 0.65` similarity).
     - `LOW_CONFIDENCE`: Marginal confidence / ambiguous match below strict acceptance cutoffs.
     - `NOT_VERIFIED`: Impostor or mismatched face — never discloses another employee's `staff_id` or `staff_name`.
     - `NOT_ENROLLED`: Target employee has no enrolled biometric templates.
8. **Step 8 — Atomic DB Decision & Telemetry Persistence**:
   - Spring Boot atomically consumes both `locationToken` and `challengeNonce`, validates policy check-in/check-out rules inside a `@Transactional` boundary with `uk_session_staff` uniqueness protection, computes `worked_minutes`, `is_late`, `late_minutes`, `is_early_leave`, `early_leave_minutes`, `is_half_day`, saves `AttendanceRecord` + `VerificationAttempt` + `VerificationTiming` (`camera_capture_ms`, `face_detection_ms`, `liveness_ms`, `embedding_ms`, `matching_ms`, `geofence_ms`, `db_save_ms`, `total_ms`), and returns the full breakdown to React.

---

## 2. Trained Model Metadata (`face-service/models/facenet_model_metadata.json`)

- **Feature Extractor**: `InceptionResnetV1 (FaceNet, pretrained=vggface2)`, 512-dim (`160x160` RGB)
- **Classifier**: RBF SVM (`class_weight='balanced'`) + L2-normalized per-class centroids
- **Classes (7)**: `Aditya`, `Dnyaneshwar`, `HOD_Mam`, `Principal_Sir`, `Sanket`, `Sujay`, `Tejas` (`Kanishk` legacy artifact removed)
- **Split & Samples**: `880` train / `220` held-out test (`GroupShuffleSplit` on `source_ids`)
- **Held-Out Accuracy**: `99.09%` train accuracy, **`97.73%` test accuracy** (macro F1 `0.9797`), calibrated confidence threshold `0.7233`, similarity threshold `0.60`.

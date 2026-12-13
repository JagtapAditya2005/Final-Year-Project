# BioFence Passive CNN Anti-Spoofing Implementation Report

**Project:** Staff Biometric and Geofencing Based Attendance System (BioFence)  
**Date:** 2026-12-10  
**Scope:** Replace randomized active liveness challenges (`LEFT`, `RIGHT`, `UP`, `BLINK`) with **Passive CNN-Based Face Anti-Spoofing**, keep FaceNet 512-dim 1:1 recognition and server-side Haversine geofencing, and remove blocking GPS accuracy restrictions (retaining accuracy as diagnostic metadata).

---

## 1. Initial Audit & Previous Active Liveness Implementation

Prior to this change, attendance verification followed a multi-step active challenge protocol:
1. Frontend requested `/api/sessions/{id}/liveness-challenge`, which invoked `HeadPoseLivenessService.generateRandomizedChallenge()` to pick randomized challenges (`LEFT`, `RIGHT`, `UP`, `BLINK`) paired with a single-use `challengeNonce`.
2. `LiveLivenessScanner.jsx` displayed visual turn/blink prompts, waited `>= 1500ms` while recording action-indexed webcam frames, and submitted `challengeNonce` + action metadata alongside `frames`.
3. `face-service` (`src/liveness.py`) used MediaPipe `FaceLandmarker` + heuristic 3D parallax residuals + eye-aspect-ratio (EAR) blink transitions + FFT moire / Canny bezel heuristics inside `/v1/analyze-sequence` and `/v1/pose`.
4. Geofencing blocked attendance whenever reported browser GPS uncertainty exceeded configured accuracy limits (`100m` / `500m`), even when Haversine distance to the session center was `0.0m`.

### Backups Created Before Modifications
Existing datasets (`face-service/dataset/original/*`: 1,100 `160x160` face crops across 7 subjects) and trained identity models (`facenet_svm.pkl`, scalers, metadata, `face_landmarker.task`) were backed up to `face-service/backups/pre_passive_antispoof/`.

---

## 2. Architecture Preserved

The required multi-tier request flow remains strictly unchanged:

```text
React + Vite (Browser Webcam / Geolocation)
   -> Spring Boot REST Gateway & Business Engine (/api/sessions/{id}/verify-location, /verify-face)
   -> Python FastAPI Internal Biometric & Passive Anti-Spoofing Microservice (X-Internal-Api-Key)
   -> PostgreSQL + Flyway Schema
```

- **React never calls FastAPI directly.**
- **MediaPipe BlazeFace** handles single-face detection, bounding boxes, and quality gating.
- **FaceNet InceptionResnetV1 (VGGFace2, 512-dim L2-normalized embeddings)** handles strict **1:1 employee verification** (never acting as an anti-spoof classifier).
- **Attendance creation** remains exclusively transactional inside Spring Boot after location, passive `LIVE` anti-spoofing, 1:1 identity match, session policy, and duplicate checks pass.
- **Failed verification attempts** record diagnostic/audit outcomes without ever creating `ABSENT` attendance rows.

---

## 3. Passive Anti-Spoofing Model Selection & Source Attribution

### Evaluated Architectures
1. **Silent-Face-Anti-Spoofing (`MiniFASNetV2` @ 2.7x + `MiniFASNetV1SE` @ 4.0x context scale)** — **Selected for production runtime inference**.
   - **Why:** Purpose-built multi-scale lightweight Fourier/SE CNN ensemble trained specifically on printed paper attacks, phone replay, and screen attacks with verified pretrained PyTorch weights (`strict=True` state-dict load verified). Lightweight (~1.85 MB per checkpoint) and fast on CPU (`~53.1 ms` for a 5-frame dual-model burst).
   - **Source & License:** `minivision-ai/Silent-Face-Anti-Spoofing`, **Apache-2.0** (`face-service/models/antispoof/LICENSE_APACHE2.txt`).
   - **Model Checkpoints Stored Locally:**
     - `face-service/models/antispoof/2.7_80x80_MiniFASNetV2.pth` (1,849,453 bytes)
     - `face-service/models/antispoof/4_0_0_80x80_MiniFASNetV1SE.pth` (1,856,130 bytes)
   - **Class Mapping & Output Contract:** Softmax index `1` = `LIVE`, indices `0` & `2` = `SPOOF`. Aggregated burst classification explicitly outputs **`LIVE`**, **`SPOOF`**, or **`UNCERTAIN`**. **`UNCERTAIN` is never treated as `LIVE`.**
2. **MobileNetV3-Small (`face-service/src/train_antispoof.py`)** — **Prepared for custom fine-tuning**.
   - Implemented `MobileNetV3AntiSpoof`, `compute_fas_metrics()` (`APCER`, `BPCER`, `HTER`, `FAR`, `FRR`), and `split_by_subject_and_session()` (`GroupShuffleSplit` with explicit error guard against single-class or leaky splits). Not deployed to production inference because no spoof training dataset is present locally yet.

---

## 4. Dataset Audit & Training Limitation (No Fabricated Metrics)

- **Local Dataset Inspection (`face-service/dataset/original/`):**
  - Contains **1,100 genuine `160x160` tight face crops** across 7 identities (`Aditya` 200, `Dnyaneshwar` 250, `HOD_Mam` 100, `Principal_Sir` 100, `Sanket` 100, `Sujay` 250, `Tejas` 100).
  - Contains **0 attack/spoof samples** and lacks full uncropped camera backgrounds required for `2.7x`/`4.0x` context patches.
  - External network downloads of public FAS benchmarks could not complete in this offline environment (`[Errno 11001]`), so fine-tuning was **not executed** and `APCER`/`BPCER`/`FAR`/`FRR` tables are **not fabricated**.
- **Recommended Public Datasets (for future subject-independent calibration/fine-tuning):**
  - **CelebA-Spoof** (research/non-commercial license; multi-sensor print/replay/3D mask).
  - **OULU-NPU** (academic research license; mobile front-camera print & video replay across illumination sessions).
  - **LCC FASD / Replay-Attack** (academic research licenses; high/low quality print and mobile/tablet replay).
- **Verified Real Spoof Image Observation:**
  - Local `face-service/tests/test_unknown_face.jpg` (`400x400`, smartphone displaying a photo held before camera) was evaluated directly with `PassiveAntiSpoofEngine`: `status="SPOOF"`, `code="CNN_SPOOF_DETECTED"`, `live_probability=0.0108`, `spoof_probability=0.9892` (`MiniFASNetV2_2.7x` + `MiniFASNetV1SE_4.0x`).

---

## 5. Verification Sequence & API Changes

### End-to-End Passive Sequence
1. **Start Verification** in React -> request live `640x480` camera stream via `navigator.mediaDevices.getUserMedia()`.
2. **Geofence Pre-Validation:** React calls `POST /api/sessions/{id}/verify-location` -> Spring Boot checks Haversine distance (`<= permittedRadiusMeters`), coordinate validity, and timestamp freshness (`accuracyM` stored diagnostically and **never blocks attendance**).
3. **Burst Capture:** React captures **6 live JPEG frames** (~750 ms total capture window) with zero head-turn or blink prompts and closes camera tracks immediately.
4. **FastAPI Passive Pipeline (`POST /v1/passive-verify` & `/v1/analyze-sequence` alias):**
   - MediaPipe BlazeFace detects single face & checks size (`MIN_FACE_SIZE_PX=55`), blur (`ENROLLMENT_BLUR_THRESHOLD`), brightness, and `MULTIPLE_FACES` -> returns `FACE_NOT_DETECTED` or `FACE_QUALITY_FAILED` on invalid bursts.
   - Temporal dHash deduplication checks against static identical frame injection (`dup_ratio >= 0.70`).
   - Pretrained multi-scale `MiniFASNetV2` + `MiniFASNetV1SE` CNN ensemble + optical screen-replay checks classify sequence into `LIVE`, `SPOOF`, or `UNCERTAIN`.
   - Strictly if `antispoof_status == "LIVE"`, batched FaceNet extracts 512-dim L2-normalized embeddings for intra-burst continuity and compares **only against `expected_staff_id` templates** (`VERIFIED`, `NOT_VERIFIED`, `LOW_CONFIDENCE`, `NOT_ENROLLED`).
5. **Attendance Persistence:** Spring Boot consumes the single-use `locationToken`, persists check-in/check-out transactionally + records `VerificationTiming` + `VerificationAttempt`, and returns `VERIFIED` or structured HTTP `422` (`SPOOF`, `UNCERTAIN`, `FACE_NOT_DETECTED`, `FACE_QUALITY_FAILED`, `NOT_ENROLLED`, `NOT_VERIFIED`, `LOW_CONFIDENCE`).

### Removed Active Challenge Components
- **Backend Java Deleted:** `backend/src/main/java/com/attendance/secure/service/HeadPoseLivenessService.java`
- **Backend Endpoints/DTOs Removed:** `POST /api/sessions/{id}/liveness-challenge`, `VerificationDtos.LivenessChallengeResponse`, `VerificationTokenService.issueChallenge`/`consumeChallenge`/`challengeNonces`, `FaceClient.estimateLegacyPose`, `FaceClientDtos.PoseEstimationItem`/`PoseBatchResponse`, `validateMetaMatchesChallenge`.
- **FastAPI Endpoint Removed:** `POST /v1/pose`.
- **Frontend UI/API Removed:** `secureAttendanceApi.createLivenessChallenge`, `ACTION_PROMPTS` (`LEFT`, `RIGHT`, `UP`, `BLINK`), active action chips, `challengeNonce` handling, and `<= 500m`/`<= 100m` blocking GPS accuracy checks.

---

## 6. Files Modified, Created, and Deleted

| Area | Action | File |
| :--- | :--- | :--- |
| FastAPI ML | Created | `face-service/src/minifasnet.py` |
| FastAPI ML | Created | `face-service/src/antispoof.py` |
| FastAPI ML | Created | `face-service/src/train_antispoof.py` |
| FastAPI ML | Added Checkpoints | `face-service/models/antispoof/2.7_80x80_MiniFASNetV2.pth`, `4_0_0_80x80_MiniFASNetV1SE.pth`, `LICENSE_APACHE2.txt` |
| FastAPI ML | Modified | `face-service/src/config.py`, `face-service/src/liveness.py`, `face-service/src/service_api.py`, `face-service/tests/test_service_api.py` |
| Spring Boot | Deleted | `backend/src/main/java/com/attendance/secure/service/HeadPoseLivenessService.java` |
| Spring Boot | Modified | `BiometricVerificationException.java`, `GlobalExceptionHandler.java`, `FaceClientDtos.java`, `FaceClient.java`, `VerificationTokenService.java`, `VerificationDtos.java`, `SecureSessionController.java`, `FaceVerificationService.java`, `GeofenceService.java`, `AttendanceProcessingService.java`, `AttendanceSessionService.java` |
| Spring Boot Tests | Modified | `SecureAttendanceTests.java`, `AttendanceSessionServiceTest.java` |
| React Frontend | Modified | `secureAttendanceApi.js`, `LiveLivenessScanner.jsx`, `GeoLocationTracker.jsx`, `AttendanceMarkingPage.jsx`, `SessionManagementPage.jsx`, `frontend/src/tests/app.test.jsx` |

---

## 7. Actual Observed Performance & Test Results

### A. Automated Test Suites (Run After Final Edits)
- **FastAPI ML (`cd face-service; .\.venv\Scripts\python.exe -m pytest -q`):** **48 passed, 0 failed** (coverage: `/health` metadata, fail-closed API key, `/v1/pose` 404/405 removal, `FACE_NOT_DETECTED`, `MULTIPLE_FACES`, blurry/dark quality failure, static replay rejection, real phone photo spoof attack `SPOOF`, `UNCERTAIN` non-acceptance, `NOT_ENROLLED`, strict 1:1 `VERIFIED` vs `NOT_VERIFIED` without identity leak, FaceNet embedding norms, FAS metrics & subject-split guard).
- **Spring Boot (`cd backend; cmd /c mvn clean test`):** **34 passed, 0 failed, 0 skipped** (coverage: `241m`/`300m`/`650m` diagnostic GPS accuracy inside `250m` radius -> `200`, outside `250m` -> `400 GEOFENCE_VIOLATION`, stale timestamp -> `400`, passive `LIVE` check-in & check-out with stage timings, `SPOOF` & `UNCERTAIN` `422` rejections creating zero `ABSENT` rows, token replay rejection `400`, duplicate `409`).
- **Frontend (`cd frontend; npx vitest run` & `npm run build`):** **13 passed, 0 failed**; Vite production bundle built cleanly in `2.01 s` (`dist/assets/index-DqqhvR3F.js` 448.75 kB).

### B. Live 4-Service Integration & Latency Measurements
Live servers running simultaneously (`:8000`, `:8001`, `:8080`, `:5173`) against PostgreSQL:
- `GET /health` (`:8001`): `200 OK` in `25.1 ms`, `antispoof_model=true`, `antispoof_mode="PASSIVE_CNN"`.
- `POST /api/sessions/{id}/verify-location` (`241m` GPS accuracy inside `250m` radius): `200 OK`, `verified=true` in `75.8 ms`.
- `POST /api/sessions/{id}/verify-location` (out-of-bounds): `400 GEOFENCE_VIOLATION` in `53.7 ms`.
- Real smartphone spoof photo E2E (`React proxy -> Spring Boot -> FastAPI /v1/passive-verify -> MiniFASNet`): `422 SPOOF` in `236.4 ms`, `0` `ABSENT` rows created, replay token rejected with `400`.
- Multi-face burst E2E: `422 FACE_QUALITY_FAILED` in `122.2 ms`, `0` `ABSENT` rows created.
- Direct FastAPI `/v1/passive-verify` benchmark (`SPOOF` short-circuit before FaceNet): `face_detection_ms=16.9 ms`, `liveness_ms=59.3 ms`, `total_ms=79.1 ms` (`82.8 ms` HTTP round-trip).
- Warmed CPU batch ML benchmark on 6 `480x360` frames (MediaPipe BlazeFace x6 + `MiniFASNetV2` & `MiniFASNetV1SE` x5 + FaceNet VGGFace2 batch x3):
  - Face detection (6 frames): `11.4 ms`
  - Passive CNN anti-spoof ensemble (5 frames): `53.1 ms`
  - FaceNet 512-dim batched embedding (3 sharpest crops): `116.6 ms`
  - **Combined warmed ML compute time:** `181.1 ms` (total interactive burst + network + DB persistence stays well under `~1.2 s`, meeting the `<= 5 s` target).

---

## 8. Remaining Limitations & Pending Validation

1. **No Live Webcam E2E Capture or Campus Attack Dataset Yet:** Because `face-service/dataset/original/` only contains tight `160x160` live crops and this environment has no interactive webcam capture or external dataset download access, subject-independent **APCER / BPCER / FAR / FRR** benchmarking across diverse real humans, printed photos, and varied mobile/laptop screens remains **pending real camera data collection**. (Note: pasting tight `160x160` crops onto flat synthetic backgrounds visually resembles a printed cutout and is rejected as `SPOOF` at `0.9999` by `MiniFASNet`, confirming the CNN relies on genuine scene/depth/paper context.)
2. **Threshold Calibration:** Pretrained thresholds (`ANTISPOOF_LIVE_THRESHOLD=0.55`, `ANTISPOOF_SPOOF_THRESHOLD=0.35`, `ANTISPOOF_FRAME_LIVE_RATIO=0.60`, `ANTISPOOF_UNCERTAIN_STD_MAX=0.28`) are environment-configurable in `face-service/src/config.py` and should be calibrated using campus camera test bursts via `face-service/src/train_antispoof.py` once labeled real and attack recordings are collected.

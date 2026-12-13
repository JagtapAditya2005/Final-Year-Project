# PROJECT_AUDIT.md — Staff Biometric and Geofencing Based Attendance System

**Audit Date:** 2026-12-10  
**Workspace:** `a:\SEM-VII\Project\Project`

---

## 1. Existing Architecture

The repository implements a three-tier architecture:

```text
React 18 + Vite + Tailwind CSS (frontend/, port 5173)
   │  REST over Vite proxy (/api -> http://localhost:8080, JWT Bearer)
   ▼
Spring Boot 3.3.4 / Java (backend/, port 8080)
   ├── PostgreSQL 18 (attendance_db, port 5432, Flyway V1–V6)
   ├── FastAPI Model Service (face-service/src/api.py, port 8000)
   └── FastAPI Liveness & Embedding Service (face-service/src/service_api.py, port 8001)
```

- **Frontend** (`frontend/`): React 18 SPA using `AuthContext`, `ThemeContext`, `ToastContext`, `src/services/api.js` (`/api/v1/*`), and `src/services/secureAttendanceApi.js` (`/api/sessions/*`). Never communicates directly with FastAPI.
- **Main Backend** (`backend/`): Spring Boot 3.3.4 with Spring Security stateless HS256 JWT, Spring Data JPA, Flyway migrations (`V1`–`V6`), OpenAPI/Swagger, Commons CSV export, and Spring Mail (Brevo SMTP).
- **ML Backend** (`face-service/`): Consolidated Python 3.12 FastAPI microservices powered by MediaPipe BlazeFace (`blaze_face_short_range.tflite`), MediaPipe FaceLandmarker (`face_landmarker.task`), FaceNet `InceptionResnetV1` (`vggface2`, 512-dim embeddings), and calibrated RBF-kernel `SVC` + L2 class centroids.

---

## 2. Existing Working Features

- **Authentication & Password Reset (`AuthController`, `AuthService`, `LoginPage`)**:
  - Username/email + password login issuing JWT tokens with `userId`, `staffProfileId`, `staffCode`, `roles`.
  - 2-step Forgot Password flow via 6-digit email OTP (`PasswordResetOtp`, 10-minute expiry) and authenticated password change.
- **Staff Directory & Biometric Enrollment (`StaffController`, `StaffService`, `StaffManagementPage`)**:
  - Admin staff creation with auto-suggested `EMPxxx` codes, status toggling, search/department filtering, and multi-sample face capture.
  - Extracts 512-dim FaceNet embeddings stored in `biometric_enrollments.face_embedding_json` (`V5`) and trains/reloads the SVM classifier.
- **Geofenced Attendance Sessions (`AttendanceSessionController`, `AttendanceSessionService`, `SessionManagementPage`)**:
  - Admin/Teacher creation of sessions with campus center coordinates, radius (`>= 5m`), start/end window, optional department scope, auto-creation of default `ABSENT` records, manual close, and scheduled auto-expiry (`@Scheduled(fixedRate = 60000)`).
- **Dual-Gate Live Liveness & Geofence Attendance (`SecureSessionController`, `FaceVerificationService`, `LiveLivenessScanner`, `GeoLocationTracker`)**:
  - `POST /api/sessions/{id}/verify-location`: Server-side Haversine validation (`HaversineDistanceCalculator`), GPS accuracy & clock skew checks, single-use `locationToken`.
  - `POST /api/sessions/{id}/liveness-challenge`: Randomized 2-action challenge (`LEFT`, `RIGHT`, `UP`, `BLINK`) + single-use `challengeNonce`.
  - `POST /api/sessions/{id}/verify-face`: Consumes tokens atomically, calls FastAPI `/v1/analyze-sequence` (temporal checks, landmark presence, active actions, 3D parallax, passive texture/FFT moiré/bezel/gamut spoof checks, batched FaceNet continuity), matches embedding or SVM identity, and persists `AttendanceRecord` with `uk_session_staff` idempotency.
- **Dashboards & Reporting (`DashboardController`, `ReportController`, `DashboardPage`, `ReportsPage`)**:
  - Admin/Teacher KPI summary, 7-day trend, staff personal summary, filtered attendance reports, CSV export, verification attempt logs, and direct manual attendance correction (`PATCH /api/v1/attendance/{id}/correct`).

---

## 3. Incomplete & Missing Features

1. **5-Second Employee-Specific Verification Contract**:
   - No `verificationSessionId` / `attendanceRequestType` initialization handoff to FastAPI to pre-check employee enrollment/status.
   - `api.py` `/api/v1/verify` and `service_api.py` `/v1/analyze-sequence` run global `1:N` classification across all classes instead of strict `1:1` comparison against only the requested Employee ID.
   - Missing structured status responses: `VERIFIED`, `NOT_VERIFIED`, `NOT_ENROLLED`, `LOW_CONFIDENCE`.
   - No per-stage performance timing metrics (`camera_capture_ms`, `face_detection_ms`, `liveness_ms`, `embedding_ms`, `matching_ms`, `geofence_ms`, `db_save_ms`, `total_ms`).
2. **Biometric Enrollment Lifecycle**:
   - Attendance is not cleanly blocked with `NOT_ENROLLED` across all paths before enrollment completion.
   - Raw cropped `.jpg` face photos are saved to `face-service/dataset/original/<name>/` and baked into `face-service/Dockerfile`.
   - No biometric consent tracking, retention metadata, or secure biometric deletion / re-enrollment APIs.
3. **Attendance Check-Out & Shift Rules**:
   - Only single check-in (`marked_at`) exists on `attendance_records`; no check-out (`check_out_at`, check-out coordinates/method), working hours calculation, late-arrival/early-leaving flags, or half-day tracking.
   - No staff-submitted attendance correction requests with approval workflow and immutable `correction_history`.
4. **Leave, On-Duty, Holiday & Salary Deduction Management**:
   - Missing tables, entities, services, and UI for `departments`, `designations`, `attendance_policies`, `leave_types`, `leave_balances`, `leave_requests`, `on_duty_requests`, `holidays`, and `salary_structures` / `salary_deductions`.

---

## 4. Bugs & Broken Integrations

1. **Uncompilable DTO (`backend/.../dto/StaffDtos.java`)**: `UpdateStaffRequest` defines `getMobileNumber()` / `setMobileNumber()` referencing an undeclared `mobileNumber` field; `StaffService.updateStaff()` maps `request.getPhone()` into `user.setMobileNumber(...)`.
2. **Backend Test Failures Under JDK 25 (`pom.xml` / Surefire)**: 15 of 28 backend tests fail because Spring Boot `3.3.4`'s ByteBuddy version does not support Java 25 (`classfile 69`) when Mockito mocks `FaceClient` and `EmailService`.
3. **Frontend Broken Shared Props**:
   - `Pagination` (`Pagination.jsx`) expects `totalPages`, `totalElements`, 0-indexed `currentPage`, `pageSize`; `ReportsPage.jsx` and `StaffManagementPage.jsx` pass `page` (1-indexed) and `totalItems`, so pagination never renders.
   - `ConfirmationDialog` expects `isDanger` and `isLoading`; `SessionManagementPage.jsx` and `StaffManagementPage.jsx` pass `variant="danger"`.
   - `TableSkeleton` expects `cols`; `ReportsPage.jsx` passes `columns={7}`.
4. **Frontend Data & UX Bugs**:
   - `ProfilePage.jsx` hardcodes `"Computer Engineering"` and `"ENROLLED / 100 frames"` instead of reading real user/biometric status.
   - `StaffManagementPage.jsx` omits `mobileNumber` in `formData` initialization (`handleOpenAddModal`) and duplicates webcam code 3 times alongside unused `CameraCapture.jsx`.
   - `AttendanceMarkingPage.jsx` and `SecureMarkAttendancePage.jsx` duplicate the same geofence + `LiveLivenessScanner` flow.
   - `SessionManagementPage.jsx` formats `datetime-local` using `.toISOString()` (UTC offset bug).
   - `DashboardPage.jsx` uses `presentToday * 25` for department progress bar width and `DashboardService.java` uses `ZoneOffset.UTC` day boundaries, omits `EXCUSED` from `totalSessions`, and hardcodes `totalStaff = 0` in `DepartmentStat`.
   - `StaffController.getStaff()` passes unvalidated `sort` parameter directly to `Sort.by()`.
   - `AttendanceProcessingService.markAttendance()` ignores `MarkAttendanceRequest.challengeNonce` and `accuracyMeters`.
   - `FastApiBiometricClient` stores `minSimilarityThreshold` without enforcing it.
   - `VerificationTokenService` stores tokens only in single-JVM `ConcurrentHashMap`s and purges only on `issue*`.

---

## 5. Security Vulnerabilities

1. **CRITICAL — Secrets & Credentials in Tracked/Local Files**:
   - `backend/.env` and `.env` contain live SMTP passwords (`SPRING_MAIL_PASSWORD`), DB passwords, JWT secret, and internal `FACE_SERVICE_API_KEY`.
   - `application.yml` and `JwtTokenProvider.java` contain hardcoded fallback JWT secrets and DB passwords; `JwtTokenProvider` zero-pads short secrets instead of failing fast.
2. **CRITICAL — `DataInitializer` Password Reset on Every Boot**:
   - `DataInitializer.run()` overwrites `admin`, `teacher`, and `EMP001`–`EMP006` password hashes back to `Admin@123`, `Teacher@123`, `Staff@123` on every application startup if changed.
3. **HIGH — Unauthenticated `face-service/src/api.py` & Wildcard CORS**:
   - `api.py` (port `8000`) lacks `X-Internal-Api-Key` verification and uses `allow_origins=["*"]` with `allow_credentials=True`.
4. **HIGH — Client-Side GPS Simulation & Static Legacy Bypass**:
   - `GeoLocationTracker.jsx` renders `"Simulate Campus GPS"` / `"Simulate Location at Session Coordinates"` buttons in the production UI, letting users bypass real GPS coordinates.
   - `POST /api/v1/attendance/mark` accepts a single static image with no liveness check and ignores GPS accuracy.
5. **HIGH — Employee Identity Leakage on Mismatch**:
   - `api.py::verify_staff_identity` returns `verified_staff_id` and `verified_staff_name` of a *different* matched employee when verification fails for the requested user.
6. **HIGH — OTP Enumeration, Email Leakage & Missing Rate Limit**:
   - `AuthService.sendPasswordResetOtp()` throws `404` on unknown accounts, returns unmasked `email`, and has no attempt/rate limiting on 6-digit OTP verification.
7. **MEDIUM — Public Swagger, Verbose Errors & Untrusted `X-Forwarded-For`**:
   - `SecurityConfig` exposes `/v3/api-docs/**` and `/swagger-ui/**` publicly; `application.yml` sets `server.error.include-message: always`; controllers trust `X-Forwarded-For` directly; `verification_attempts.failure_reason` (`VARCHAR(255)`) can truncate/fail on long error bodies.
8. **MEDIUM — Light/White UI & `dark:` Variant Bug**:
   - `frontend/src/index.css` defaults to dark mode, omits `@custom-variant dark`, and several charts/modals hardcode dark hex/slate classes that break light-mode contrast.

---

## 6. ML Limitations

1. **Global 1:N Classifier Leakage & Mismatched Artifacts**:
   - `face-service/models/` artifacts (`facenet_model_metadata.json`, `staff_facenet_svm.joblib`, `facenet_class_centroids.npy`) contain **8 classes** including `"Kanishk"` (`350` images), while `dataset/original/` contains **7 classes** (`Kanishk` absent, `Tejas` present), causing `Sujay` misclassifications (`11/50` in metadata).
   - `train_facenet_svm.py` splits by image instead of `source_ids` (burst/augmentation leakage), calibrates thresholds in-sample without an OOD impostor set, and runtime overrides thresholds (`0.60`/`0.55` vs `0.75`/`0.55`).
2. **Liveness Hardening Needed**:
   - `BLINK` only checks `min <= 0.20 and max >= 0.25` without temporal `open -> closed -> open` transition ordering.
   - `check_3d_parallax` fails open (`True, 0.05`) when `estimateAffinePartial2D` returns `None`, and is skipped when no frame reaches `|yaw| >= 12°`.
   - `FaceLandmarker` uses `num_faces=1` (cannot detect multiple faces in sequence frames), and sequence frames lack blur/brightness/face-size checks.
   - `api.py` and `service_api.py` run blocking CPU inference on `async def` loops, hardcode `device="cpu"`, and `api.py` unnecessarily loads `MobileNetV3FeatureExtractor`.

---

## 7. Database Issues

1. **Missing Domain Tables**: No normalized `departments`, `designations`, `attendance_policies`, `leave_types`, `leave_balances`, `leave_requests`, `on_duty_requests`, `holidays`, `attendance_corrections`, `biometric_consents`, `salary_structures`, `salary_deductions`, or `verification_metrics`.
2. **Missing Columns on Core Tables**:
   - `attendance_records` lacks `check_out_at`, `check_out_latitude`, `check_out_longitude`, `check_out_distance_meters`, `check_out_confidence_score`, `worked_minutes`, `is_late`, `late_minutes`, `is_early_leave`, `early_leave_minutes`, `is_half_day`, `verification_session_id`.
   - `biometric_enrollments` lacks `consent_given`, `consent_timestamp`, `consent_version`, `retention_until`, `deleted_at`, and dedicated template table `face_templates`.
3. **Missing Indexes & Constraints**:
   - Missing indexes on `verification_attempts(session_id)`, `verification_attempts(staff_profile_id)`, `audit_logs(user_id)`, `audit_logs(entity_type, entity_id)`, `attendance_sessions(created_by_user_id)`.
   - `verification_attempts.failure_reason` (`VARCHAR(255)`) too narrow for full diagnostic text.
   - `password_reset_otps` lacks `attempt_count` and `last_attempt_at`.

---

## 8. Recommended Implementation Roadmap

1. **Database (`V7`–`V8` Flyway Migrations)**: Add missing indexes/constraints, check-out/late/early columns on `attendance_records`, biometric consent & `face_templates` table, and new tables for `departments`, `designations`, `attendance_policies`, `leave_types`, `leave_balances`, `leave_requests`, `on_duty_requests`, `holidays`, `attendance_corrections`, `salary_structures`, `salary_deductions`, and `verification_timings`.
2. **Security & Bug Fixes**: Fix `StaffDtos.UpdateStaffRequest` compile bug, fix Java 25 Mockito compatibility in `pom.xml`, disable password resets in `DataInitializer` unless opt-in, remove hardcoded JWT/DB fallbacks in production profiles, protect `face-service/src/api.py` with `X-Internal-Api-Key` and strict CORS, remove GPS simulation in production UI, harden OTP reset, and rotate/clean `.env.example`.
3. **5-Second Employee-Specific Verification Pipeline**:
   - Strict `1:1` matching for requested `staffCode` (`VERIFIED`, `NOT_VERIFIED`, `NOT_ENROLLED`, `LOW_CONFIDENCE`), never leaking another employee's name.
   - Stage-level timing telemetry across camera capture, face detection, liveness, embedding extraction, matching, geofence, DB save, and total duration.
   - Multi-signal liveness (`open -> closed -> open` blink sequence, 3D parallax fail-closed, multi-face rejection, blur/lighting/size quality checks, spoof rejection) and calibrated thresholds + retrained 7-class model without raw photo retention requirements.
   - Non-blocking `run_in_threadpool` in FastAPI with CUDA/CPU auto-detection and single-instance shared ML models.
4. **Full Attendance, Leave, Holiday & Salary Backend + Light-Theme React UI**:
   - Check-in / Check-out with working hours, late/early/half-day calculation, correction request & approval history, leave/OD/holiday management, and configurable salary deduction calculation.
   - Clean white/light professional React UI with responsive mobile layouts, fixed pagination/dialogs/skeletons, and full staff & admin workflows.
5. **Comprehensive Automated Test Suites & Deliverables**:
   - ML, Backend, Frontend, and Integration tests + all 10 required markdown reports.

# UPDATED_ARCHITECTURE.md — Staff Biometric and Geofencing Based Attendance System

**Updated:** 2026-12-10  
**Workspace:** `a:\SEM-VII\Project\Project`

---

## 1. High-Level System Architecture

The system maintains a strict three-tier boundary so browser clients never communicate directly with Python ML microservices:

```text
React 18 + Vite + Tailwind CSS (frontend/, :5173)
   │  HTTP/JSON & Multipart via Vite Proxy (/api -> http://localhost:8080, JWT Bearer)
   ▼
Spring Boot 3.3.4 / Java 21–25 (backend/, :8080)
   ├── PostgreSQL 18 (attendance_db, :5432, Flyway V1–V7)
   ├── FastAPI Model & Enrollment Service (face-service/src/api.py, :8000)
   └── FastAPI Liveness & Verification Service (face-service/src/service_api.py, :8001)
          ▲
          │  Internal Service Auth Header: X-Internal-Api-Key
          └── Spring Boot RestTemplate / FaceClient / FastApiBiometricClient only
```

### Architectural Rules Enforced
1. **Strict `React -> Spring Boot -> FastAPI` Boundary**: `frontend/src/services/api.js` (`/api/v1/*`) and `frontend/src/services/secureAttendanceApi.js` (`/api/*`) communicate exclusively with Spring Boot. Neither React nor browser JavaScript calls ports `8000` or `8001`.
2. **Backend-Owned Business Decisions**: Spring Boot owns authentication, active staff verification, enrollment readiness, Haversine geofencing, configurable GPS accuracy enforcement (`500m` default), timestamp freshness enforcement, single-use token consumption, attendance check-in/check-out persistence, leave/on-duty approvals, policy evaluation, and payroll deductions.
3. **Strict 1:1 Employee Verification**: FastAPI receives `expected_staff_id` / `expected_staff_name` and optional DB templates (`enrolled_templates_json`) from Spring Boot, matching captured faces strictly against that employee only.

---

## 2. Module Inventory

### A. Frontend (`frontend/`)
- **Clean Light-Default Theme (`ThemeContext.jsx`, `index.css`)**: Defaults to `'light'` with Tailwind v4 `@custom-variant dark (&:where(.dark, .dark *));` and semantic status contrast CSS rules.
- **Core Workflows (`App.jsx`, `Navbar.jsx`)**:
  - `AttendanceMarkingPage.jsx` + `LiveLivenessScanner.jsx` + `GeoLocationTracker.jsx`: Unified Check-In & Check-Out dual-gate geofence + live frame-sequence verification (6–8 frames, stage timing telemetry), enrollment warning, recent attendance table, and Correction Request modal. Client-side GPS bypass buttons were removed.
  - `DashboardPage.jsx` + `AttendancePieChart.jsx` + `WeeklyBarChart.jsx`: Role-scoped Staff personal analytics and Admin/Teacher institutional KPIs with department turnaround percentages.
  - `SessionManagementPage.jsx`: Geofenced session creation with local datetime defaults and dynamic department scoping.
  - `StaffManagementPage.jsx`: Staff registration, profile editing (`Edit Staff`), biometric consent checkbox, webcam capture / retraining, biometric deletion (`Delete Templates`), and 0-indexed server pagination.
  - `LeaveHolidayPage.jsx`: Casual/Sick/Earned/LWP leave balances, half-day leave and on-duty applications, Admin/Teacher approvals queue, and institutional holiday calendar.
  - `AdminOperationsPage.jsx`: Staff monthly salary summary view; Admin/Teacher Attendance Corrections queue, Monthly Salary Deduction Calculator & Salary Structure management, Institutional Attendance Policy configuration, Department & Designation CRUD, and 5-Second Verification Latency Telemetry dashboard.
  - `ReportsPage.jsx`: Paginated attendance history (with check-in, check-out, worked minutes), security verification attempt logs, dynamic department filter, debounced staff search, CSV export, and audit override modal.
  - `ProfilePage.jsx`: Live user profile + department/designation display, password update, live biometric enrollment status, and self-service consent + camera re-enrollment.

### B. Main Backend (`backend/`)
- **Security & Auth**: `SecurityConfig.java`, `JwtTokenProvider.java`, `AuthController.java`, `AuthService.java` (fail-fast `JWT_SECRET`, masked OTP recovery emails, 5-attempt OTP lockout, opt-in `app.seed.reset-passwords=false`).
- **Dual-Gate Verification**: `SecureSessionController.java`, `FaceVerificationService.java`, `VerificationTokenService.java`, `AttendanceProcessingService.java`, `FaceClient.java`, `FastApiBiometricClient.java`.
- **Enterprise Domain**: `OrganizationController`/`OrganizationService`, `PolicyController`/`AttendancePolicyService`, `LeaveController`/`LeaveService`, `CorrectionController`/`AttendanceCorrectionService`, `SalaryController`/`SalaryService`, `PerformanceController`.

### C. Python ML Backend (`face-service/`)
- **`src/utils.py`**: MediaPipe BlazeFace (`blaze_face_short_range.tflite`), FaceNet `InceptionResnetV1(pretrained='vggface2')` (512-dim L2-normalized embeddings, `torch.inference_mode()`, `FACENET_DEVICE=auto` CUDA->CPU fallback).
- **`src/liveness.py`**: MediaPipe `FaceLandmarker(num_faces=2)`, temporal naturalness check, `open -> closed -> open` EAR blink transition, fail-closed 3D parallax check, per-frame blur/brightness/face-ratio quality checks, passive FFT/blur/gamut spoof detector, and batched FaceNet continuity check.
- **`src/api.py` (`:8000`) & `src/service_api.py` (`:8001`)**: Fail-closed `X-Internal-Api-Key` / Bearer middleware, restricted CORS via `CORS_ALLOWED_ORIGINS`, `run_in_threadpool` async execution with locks, strict 1:1 `/api/v1/verify`, `/v1/verification/init`, `/v1/analyze-sequence`, `/api/v1/enroll` (`save_raw_photos=False`), and `DELETE /api/v1/biometrics/{staff_id}`.

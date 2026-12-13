# BioFence — Complete Project Explanation & Technical Walkthrough Guide

> **Project Name:** Staff Biometric & Geofencing Based Attendance System (**BioFence**)  
> **Purpose of this Document:** Everything you need to understand and clearly explain the project's purpose, architecture, AI/ML pipeline, geofencing math, database design, security controls, HR/salary features, testing, and cloud deployment to another person (examiner, teammate, interviewer, or reviewer).

---

## 1. Elevator Pitch (How to Explain It in 30 Seconds)

**BioFence** is a full-stack smart attendance and HR operations platform that prevents **proxy attendance**, **photo/video spoofing**, and **off-campus check-ins**.  
To mark attendance, a staff member must pass **two server-verified security gates**:

1. **Geofencing Gate:** Fresh browser GPS coordinates are validated on the Spring Boot backend using the **Haversine great-circle distance formula**, freshness limits, rate limits, and impossible-jump checks to issue a **single-use `locationToken`**.
2. **Passive AI Biometric Gate:** A short burst of ≥5 live webcam frames is sent through Spring Boot to the Python FastAPI ML service, which performs:
   - Single-face **MediaPipe BlazeFace** detection + **FaceLandmarker** + image quality checks (blur, brightness, size, duplicate frames),
   - **Passive CNN Anti-Spoofing** (**MiniFASNetV2 + MiniFASNetV1SE**) to classify the capture as `LIVE`, `SPOOF`, or `UNCERTAIN` *(no blink/head-turn prompts needed)*,
   - **512-dimensional FaceNet (`InceptionResnetV1` VGGFace2)** embedding extraction and **strict 1:1 verification** ONLY against the authenticated employee's enrolled templates.

Attendance is persisted in **PostgreSQL** only when **every** gate passes inside a database transaction. Beyond attendance marking, BioFence includes **staff onboarding with Mobile OTP first-login security**, **leave & on-duty approvals**, **holiday calendars**, **manual attendance audit overrides**, **automated monthly salary deduction calculation**, and **per-stage latency telemetry**.

---

## 2. System Architecture & Tech Stack

### Architecture Rule
```text
React Frontend (Vercel / Vite)
        │  HTTPS + JWT + JSON / Multipart Frames
        ▼
Java Spring Boot Backend (Render)  ◄──────►  PostgreSQL Database (Neon DB / Flyway V1–V14)
        │  Internal HTTP + X-Internal-Api-Key / Bearer
        ▼
Python FastAPI ML Service (Render)
  ├── MediaPipe BlazeFace & FaceLandmarker
  ├── MiniFASNetV2 (2.7x) + MiniFASNetV1SE (4.0x) Passive Anti-Spoofing
  └── FaceNet InceptionResnetV1 (VGGFace2, 512-dim) + Calibrated SVM
```

**Important Design Principle:**  
**React NEVER talks directly to FastAPI.** All business logic, authorization, geofencing, token generation, attendance rules, and database writes live inside **Spring Boot**. FastAPI is strictly a stateless internal AI microservice guarded by `X-Internal-Api-Key` / `Bearer` token authentication.

```mermaid
flowchart LR
    U["Staff / Admin Browser (HTTPS)"] -->|"JWT + REST / Multipart"| SB["Spring Boot 3.3.4 (Java 21)"]
    SB -->|"JDBC + HikariCP + Flyway"| PG["PostgreSQL (Neon DB)"]
    SB -->|"X-Internal-Api-Key"| ML["FastAPI ML Service (Python)"]
    ML -->|"Face Detection"| MP["MediaPipe BlazeFace + FaceLandmarker"]
    ML -->|"Anti-Spoof CNN"| FAS["MiniFASNetV2 + MiniFASNetV1SE"]
    ML -->|"512-D Identity"| FN["FaceNet VGGFace2 + SVM"]
```

### Technology Stack (Observed in Codebase)
| Layer | Technologies |
| :--- | :--- |
| **Frontend** | React 18.3, Vite 5.4, Tailwind CSS 4.3, `lucide-react`, Browser MediaDevices (`getUserMedia`) & Geolocation APIs |
| **Main Backend** | Java 21, Spring Boot 3.3.4 (Web, Data JPA, Security, Validation, Mail), JWT (`jjwt` 0.12.6), Flyway, HikariCP |
| **ML Microservice** | Python FastAPI, Uvicorn, PyTorch (CPU `2.2.2+cpu` / CUDA), MediaPipe Tasks (`0.10.x`), `facenet-pytorch` (InceptionResnetV1 `vggface2`), OpenCV, Scikit-Learn SVM, MiniFASNet (`Apache-2.0`) |
| **Database** | PostgreSQL (`16`/`18` in Neon, `H2` in test profile), **22 tables**, **14 Flyway migrations** (`V1`–`V14`) |
| **Cloud Deployment** | **Vercel** (Frontend), **Render Docker Web Services** (Backend + Unified `face-service`), **Neon DB** (Serverless PostgreSQL) |

---

## 3. Dual-Gate Attendance Verification Flow (End-to-End)

When a staff member opens **Mark Attendance** (`AttendanceMarkingPage.jsx`) and selects an active session & location:

```mermaid
sequenceDiagram
    participant R as React Browser UI
    participant S as Spring Boot Backend
    participant F as FastAPI ML Service
    participant DB as PostgreSQL (Neon)

    Note over R: 1. Acquire fresh GPS (watchPosition / getCurrentPosition)
    R->>S: POST /api/sessions/{id}/verify-location (lat, lng, clientTimestamp)
    S->>S: Check rate limit, GPS freshness, jump speed, Haversine distance
    S-->>R: 200 OK { locationToken (single-use), distanceMeters, distanceCheckPassed }

    Note over R: 2. Live Webcam Opens & Captures >= 5 Frames
    R->>S: POST /api/sessions/{id}/verify-face (locationToken + frames + requestType)
    S->>S: Atomically consume locationToken (prevents replay)
    S->>DB: Load staff's enrolled 512-D embeddings (face_templates)
    S->>F: POST /v1/passive-verify (frames + expected_staff_id + enrolled_templates_json)
    F->>F: BlazeFace single-face + quality + Moire/bezel + MiniFASNet LIVE/SPOOF/UNCERTAIN
    F->>F: If LIVE -> FaceNet 512-D embedding + 1:1 cosine similarity & SVM check
    F-->>S: JSON { liveness_passed, antispoof_status, verification_status, score, timings_ms }
    S->>DB: Save AttendanceRecord, VerificationAttempt, VerificationTiming
    S-->>R: 201 Created { verified: true, status, late, distanceMeters, timingsMs }
```

### Gate 1: GPS Acquisition & Server-Side Geofencing
1. **Frontend Acquisition (`frontend/src/utils/geolocation.js`, `GeoLocationTracker.jsx`):**
   - Checks secure context (`HTTPS` / `localhost`).
   - Acquires fresh GPS fixes with `enableHighAccuracy: true`, caches valid recent fixes up to `DEFAULT_MAX_GPS_AGE_MS` (`120s`, configurable by Admin policy), rejects invalid/missing/future timestamps (`>5s` future skew), and filters out duplicate cached positions.
   - Displays diagnostic GPS accuracy without blocking attendance based on an artificial indoor Wi-Fi accuracy limit (radius enforcement uses actual Haversine distance).
2. **Backend Validation (`GeofenceService.java`):**
   - **Rate Limiting:** Caps `/verify-location` calls per user per minute (`20/min` default) to prevent probing/brute-forcing coordinates.
   - **Timestamp Freshness:** Validates `clientTimestampMs` against server time (rejects stale readings exceeding policy `maxLocationAgeSeconds` or future timestamps).
   - **Impossible Jump Anti-Spoofing (`checkSuspiciousLocationJump`):** Compares coordinates against the staff member's recent `VerificationAttempt` within the last `300s`. If distance jumped `≥ 500m` at impossible speed (`> 100 m/s` default), rejects the attempt as suspicious.
   - **Haversine Distance (`HaversineDistanceCalculator.java`):** Computes exact spherical distance in metres using Earth mean radius $R = 6,371,000\text{ m}$:
     $$a = \sin^2\left(\frac{\Delta\phi}{2}\right) + \cos(\phi_1)\cos(\phi_2)\sin^2\left(\frac{\Delta\lambda}{2}\right), \quad d = 2 R \cdot \operatorname{atan2}(\sqrt{a}, \sqrt{1-a})$$
   - **Single-Use Token (`VerificationTokenService.java`):** Issues an expiring, session-bound `locationToken` that is **atomically consumed** during Step 2 so it can never be replayed.

### Gate 2: Passive Biometric Liveness & Strict 1:1 Identity Verification
1. **Camera Capture (`LiveLivenessScanner.jsx`):**
   - Opens live webcam (`navigator.mediaDevices.getUserMedia`) only after session/location readiness and closes camera tracks automatically once attendance succeeds, is already marked, or user leaves the page.
   - Captures a short burst of frames (minimum **5 frames**) and attaches `cameraCaptureMs` telemetry.
2. **Face Detection & Quality (`face-service/src/service_api.py` & `liveness.py`):**
   - Rejects **0 faces** (`NO_FACE`) or **multiple faces** (`MULTIPLE_FACES`) using MediaPipe BlazeFace + FaceLandmarker (`num_faces=2`).
   - Checks face size (`MIN_FACE_SIZE_PX = 55`, minimum frame ratio), sharpness (`Laplacian variance ≥ 50`), brightness bounds (`40.0` to `225.0`), and rejects static/frozen bursts via `dHash` Hamming distance deduplication.
3. **Passive CNN Anti-Spoofing (`face-service/src/antispoof.py` & `minifasnet.py`):**
   - Replaces older interactive challenges (`LEFT/RIGHT/UP/BLINK`) so verification feels effortless and fast.
   - Uses two pretrained **MiniFASNet** models (`Apache-2.0`, `minivision-ai/Silent-Face-Anti-Spoofing`):
     - `2.7_80x80_MiniFASNetV2.pth` (crops a `2.7x` context patch around the face at `80×80` to inspect borders/skin/screen context),
     - `4_0_0_80x80_MiniFASNetV1SE.pth` (crops a `4.0x` wide context patch at `80×80` to catch phone bezels, paper edges, hands, background reflections).
   - Also computes optical heuristics (`liveness.py`): **2D FFT Moiré frequency peaks** (screen pixel grid patterns), **Hough line bezel detection** (rectangular device edges), and **color-gamut blue-channel anomaly**.
   - Aggregates scores across frames into an explicit 3-way verdict:
     - **`LIVE`**: Proceed to identity embedding & matching.
     - **`SPOOF`**: Reject immediately (never run or reveal identity match).
     - **`UNCERTAIN`**: Reject safely and ask staff to retry in better lighting/steady hold *(never promotes `UNCERTAIN` to `LIVE`)*.
4. **Strict 1:1 FaceNet Verification (`utils.py`, `api.py`, `FaceVerificationService.java`):**
   - Crops aligned face (`160×160`), extracts an L2-normalized **512-dimensional vector** via `InceptionResnetV1(pretrained="vggface2")`, and verifies **intra-burst identity continuity** (`CONTINUITY_MIN = 0.70`) so frames cannot be swapped mid-burst.
   - Compares **only against the requested employee's** templates (`expected_staff_id`) loaded from Neon PostgreSQL `face_templates` (and SVM/centroids when available).
   - Returns `VERIFIED`, `NOT_ENROLLED`, `LOW_CONFIDENCE`, or `NOT_VERIFIED` — **never searches all staff (`1:N`) or leaks another person's name on mismatch**.
5. **Final Attendance Decision (`AttendanceProcessingService.java`):**
   - Supports both `CHECK_IN` and `CHECK_OUT` for a session.
   - Computes server-side `late` / `lateMinutes`, `earlyLeave` / `earlyLeaveMinutes`, `workedMinutes`, and `halfDay` status from `AttendancePolicy`.
   - Never creates false `ABSENT` rows when someone simply opens the page or fails GPS/camera/liveness — `ABSENT` is only finalized after a session expires (`@Scheduled autoExpireSessions` in `AttendanceSessionService.java`).
   - Saves per-stage durations (`cameraCaptureMs`, `faceDetectionMs`, `livenessMs`, `embeddingMs`, `matchingMs`, `geofenceMs`, `dbSaveMs`, `totalMs`) in `verification_timings`.

---

## 4. Roles, Onboarding & Security Model

### Three User Roles (`Role.java` & `SecurityConfig.java`)
- **`ROLE_ADMIN`:** Full system access — staff onboarding, biometric deletion/re-enrollment, departments, designations, holidays, attendance policies, salary structures & monthly deduction runs, session creation, report exports, approvals, latency telemetry.
- **`ROLE_TEACHER`:** Manage attendance sessions, manage staff/enrollment, view reports, approve/reject leaves, on-duty requests, and attendance corrections, view salary deductions & telemetry.
- **`ROLE_STAFF`:** Self-service attendance check-in/out, dashboard KPIs, self biometric status/re-enrollment, attendance history, leave & on-duty applications, correction requests, and personal salary deduction view.

### Security Highlights
- **Stateless JWT + Token Version (`JwtTokenProvider.java` & `JwtAuthenticationFilter.java`):** HMAC-SHA256 tokens signed with `JWT_SECRET` (≥256 bits). Changing password/username increments `tokenVersion`, instantly invalidating old tokens.
- **Staff First-Login Gate (`JwtAuthenticationFilter.java` & `FirstLoginVerificationPage.jsx`):** Newly created `ROLE_STAFF` accounts must verify their mobile number via **6-digit OTP** (`MobileOtpService`, rate-limited by `OtpRateLimiter`) and replace their temporary password before accessing any attendance or dashboard API.
- **FastAPI Internal Auth:** Every route in `face-service` (except `/`, `/health`, `/docs`) fails closed unless `X-Internal-Api-Key` or `Authorization: Bearer` matches `FACE_SERVICE_API_KEY` using constant-time `hmac.compare_digest`.
- **Biometric Privacy:** Staff must give explicit consent (`consentGiven`, `consentVersion`) before embedding storage. Production attendance flows store only 512-dim numerical embeddings (`face_templates` / `biometric_enrollments`), and staff biometrics can be deleted (`DELETE /api/v1/staff/{id}/biometric` → purges DB templates + `face-service` records + logs `AuditLog`).

---

## 5. Complete HR, Leave & Salary Features

1. **Attendance Sessions (`AttendanceSessionService`):** Department-scoped or campus-wide, custom latitude/longitude/radius (`≥5m`), scheduled/active/closed states, and multi-location support.
2. **Leaves & Holidays (`LeaveService`, `LeaveHolidayPage`):**
   - Configurable `leave_types` (Casual, Sick, etc., paid vs. unpaid) and per-year `leave_balances`.
   - Supports full-day and half-day (`FIRST_HALF` / `SECOND_HALF`) leaves, On-Duty requests, and institutional holiday calendar.
   - Admin/Teacher review queue with approval remarks.
3. **Attendance Corrections (`AttendanceCorrectionService`):** Staff can request audit-tracked overrides; Admin/Teacher approvals preserve full correction history instead of silently altering historical rows.
4. **Salary Deduction Calculation (`SalaryService.java`):**
   Uses configurable `salary_structures` (`monthlyBasicSalary + allowances = grossSalary`) and `attendance_policies` (`workingDaysPerMonth`, `lateGraceCountPerMonth`, `lateDeductionPerInstance`, `halfDayDeductionFactor`):
   - $\text{PerDayRate} = \frac{\text{GrossSalary}}{\text{WorkingDaysPerMonth}}$
   - $\text{LateDeduction} = \max(0, \text{LateCount} - \text{GraceCount}) \times \text{LateDeductionPerInstance}$
   - $\text{HalfDayDeduction} = \text{HalfDays} \times \text{HalfDayDeductionFactor} \times \text{PerDayRate}$
   - $\text{UnpaidLeaveDeduction} = \text{UnpaidLeaveDays} \times \text{PerDayRate}$
   - Also accounts for absent deductions according to institutional policy and saves an immutable `SalaryDeduction` + `AuditLog` record.

---

## 6. Database Schema (PostgreSQL — 22 Tables via Flyway `V1`–`V14`)

Managed automatically by **Flyway** (`backend/src/main/resources/db/migration/V1`–`V14`):
- **Core Auth & Staff:** `users`, `staff_profiles`, `departments`, `designations`, `password_reset_otps`
- **Biometrics:** `biometric_enrollments`, `face_templates` (512-D JSON embeddings per sample + `MEAN_ENROLLED`)
- **Geofence & Attendance:** `attendance_sessions`, `attendance_records`, `attendance_corrections`, `attendance_policies`
- **Leaves & Payroll:** `leave_types`, `leave_balances`, `leave_requests`, `on_duty_requests`, `holidays`, `salary_structures`, `salary_deductions`
- **Telemetry & Audit:** `verification_attempts`, `verification_timings`, `audit_logs`, `flyway_schema_history`

---

## 7. Frontend Screens (`frontend/src/pages/`)

1. **`LoginPage.jsx`:** Clean sign-in + Email/Mobile OTP Forgot Password (`ForgotPasswordFlow.jsx`) + Dark/Light mode toggle.
2. **`FirstLoginVerificationPage.jsx`:** Mandatory OTP mobile verification + password reset for first-time `ROLE_STAFF` users.
3. **`AttendanceMarkingPage.jsx`:** Dual-gate staff check-in/out workflow with step progress bar, multi-location dropdown, `GeoLocationTracker`, `LiveLivenessScanner`, and receipt summary card.
4. **`DashboardPage.jsx`:** Role-aware KPIs, `AttendancePieChart`, `WeeklyBarChart`, department stats, and biometric/security overview.
5. **`SessionManagementPage.jsx`:** Create/close geofenced attendance sessions using live browser GPS capture + mobile card layout.
6. **`StaffManagementPage.jsx`:** Staff CRUD, search, suggested next `EMPxxx` ID, Add/Edit/Biometric modals, and **FaceNet Camera Studio** (100-photo guided auto-scan).
7. **`ReportsPage.jsx`:** Attendance records + Verification/Security logs tabs, session/staff/dept/status/date filters, CSV export, and audit override modal.
8. **`LeaveHolidayPage.jsx`:** Leave balances, Leave & On-Duty request forms + histories, Admin/Teacher approvals queue, and Holiday calendar.
9. **`AdminOperationsPage.jsx`:** Staff salary deductions view, Admin corrections approval, monthly payroll deduction calculator, attendance policy editor, departments/designations CRUD, and **5-second latency breakdown telemetry**.
10. **`ProfilePage.jsx`:** Profile summary, username/password management, and staff self-service biometric re-enrollment.

---

## 8. Key Repository Map

```text
Project/
├── backend/                     # Spring Boot 3.3.4 (Java 21)
│   ├── Dockerfile               # Multi-stage Maven + Temurin 21 JRE image for Render
│   └── src/main/
│       ├── java/com/attendance/
│       │   ├── config/          # SecurityConfig, JwtTokenProvider, JwtAuthenticationFilter, DataInitializer
│       │   ├── controller/      # REST APIs (/api/v1/*, /api/sessions/*, HealthController)
│       │   ├── service/         # AttendanceProcessingService, StaffService, LeaveService, SalaryService...
│       │   ├── secure/          # GeofenceService, FaceVerificationService, VerificationTokenService, FaceClient
│       │   ├── entity/          # 21 JPA entities
│       │   └── repository/      # 21 Spring Data JPA repositories
│       └── resources/
│           ├── application.yml  # Server, HikariCP, Flyway, JWT, CORS, Biometric & Geofence props
│           └── db/migration/    # Flyway V1__initial_schema.sql .. V14__mobile_otp_authentication.sql
├── face-service/                # FastAPI ML Microservice (Python)
│   ├── Dockerfile               # Python 3.10 + CPU PyTorch 2.2.2 + MediaPipe + pre-cached VGGFace2 weights
│   ├── requirements.txt
│   ├── models/                  # BlazeFace tflite, FaceLandmarker task, MiniFASNet .pth, FaceNet SVM .joblib
│   └── src/
│       ├── service_api.py       # Primary Render entrypoint (/v1/* + mounted /api/v1/* biometric_router)
│       ├── api.py               # Legacy/enrollment router (/api/v1/predict, verify, enroll, retrain)
│       ├── antispoof.py         # MiniFASNetV2 + MiniFASNetV1SE passive CNN engine
│       ├── liveness.py          # BlazeFace + quality + dHash + FFT Moire + bezel + gamut + continuity
│       └── utils.py             # MediaPipeFaceDetector, FaceNetFeatureExtractor, MobileNetV3 helper
├── frontend/                    # React 18 + Vite + Tailwind CSS v4
│   ├── vercel.json              # SPA rewrite + camera/geolocation Permissions-Policy headers
│   └── src/
│       ├── services/            # api.js (/api/v1 & /api), secureAttendanceApi.js (/api/sessions/*)
│       ├── components/          # Navbar, GeoLocationTracker, LiveLivenessScanner, Charts, Pagination
│       ├── pages/               # 10 responsive mobile + desktop pages
│       └── utils/geolocation.js # Multi-sample GPS acquisition & Haversine evaluation
├── render.yaml                  # Render Blueprint (biofence-face-service + biofence-backend)
└── DEPLOYMENT_NEON_RENDER_VERCEL.md
```

---

## 9. Automated Test Coverage (Verified Locally)

- **Backend (`mvn test -B`):** **45 tests** covering JWT/auth & role guards, mobile OTP first-login & rate limiting, Haversine math & boundary/dateline cases, geofence freshness/jump/token consumption, passive SPOOF/UNCERTAIN rejection, duplicate check-in prevention, leave/salary calculations, Neon DB URL normalization, health endpoints, and CORS preflight patterns.
- **ML Service (`pytest -q`):** **50 tests** covering `/health`, internal API key rejection/acceptance, 0-face & multi-face rejection, image size/format limits, 512-dim L2-normalized FaceNet embeddings, MiniFASNet anti-spoofing, 1:1 target verification vs unknown rejection, isolated per-employee enrollment storage, and unified `/api/v1/*` routing.
- **Frontend (`npx vitest run`):** **18 tests** + `vite build` covering light-theme defaults, pagination, geolocation accuracy/freshness/cache/error states, `LiveLivenessScanner` passive flow & `SPOOF` UI handling, `SessionManagementPage` GPS locking, `ForgotPasswordFlow`, and mobile responsiveness classes.

---

## 10. Common Interview / Viva Questions & Concise Answers

1. **Why use Java Spring Boot AND Python FastAPI instead of just one backend?**  
   Spring Boot handles enterprise relational integrity, Flyway migrations, Spring Security RBAC, JWTs, leave/salary workflows, and transactional attendance locking, while Python excels at PyTorch/MediaPipe/OpenCV deep learning inference. Separating them keeps ML dependencies isolated and lets Spring Boot orchestrate all business rules.
2. **Why can't React call FastAPI directly?**  
   If React called FastAPI directly, a malicious user could bypass geofencing or send fabricated "verified" responses to mark attendance. By routing `React → Spring Boot → FastAPI`, Spring Boot verifies the `locationToken`, supplies the authenticated employee's own enrolled templates, and enforces all attendance rules before writing to PostgreSQL.
3. **Why replace active challenges (`LEFT/RIGHT/BLINK`) with Passive CNN Anti-Spoofing?**  
   Active challenges frustrate users, add delay, and can still be fooled by holding up a pre-recorded video. Passive multi-scale CNNs (`MiniFASNetV2 2.7x` + `MiniFASNetV1SE 4.0x`) + FFT Moiré/bezel/gamut/frame-dedup checks analyze texture, screen context, and temporal consistency automatically in ~1–2 seconds without forcing staff to blink or turn on command.
4. **Why do you use strict 1:1 verification instead of 1:N search?**  
   In a `1:N` search ("who is this face?"), an unknown visitor or lookalike could accidentally match another colleague and leak their identity or mark proxy attendance. With `1:1`, Spring Boot tells FastAPI *only* who is logged in (`EMP005`) and compares the live capture strictly against `EMP005`'s templates — returning `NOT_VERIFIED` or `LOW_CONFIDENCE` without revealing anyone else.
5. **How do you stop GPS spoofing or request replay attacks?**  
   Client timestamps are freshness-checked against server time, `/verify-location` is rate-limited, impossible physical jumps (`≥500m` at `>100 m/s`) are blocked, and `locationToken` is single-use and consumed atomically when frames are verified.
6. **How is the project deployed in production?**  
   The React SPA is hosted on **Vercel** (`HTTPS`, required for mobile camera & GPS permissions), both Dockerized services (`biofence-backend` and `biofence-face-service`) run on **Render**, and PostgreSQL (`V1`–`V14`) runs on serverless **Neon DB**.

# API_DOCUMENTATION.md — Backend & ML Internal Endpoints

**Updated:** 2026-12-10

---

## 1. Spring Boot Public / JWT-Authenticated REST API (`:8080`)

All `/api/v1/**` (except `/api/v1/auth/login` and `/api/v1/auth/forgot-password/**`) and `/api/sessions/**` require `Authorization: Bearer <JWT>`.

### Authentication (`/api/v1/auth`)
- `POST /api/v1/auth/login` — Authenticate username/email and password -> `{ token, expiresInMs, user }`
- `GET /api/v1/auth/me` — Current authenticated principal profile & role
- `POST /api/v1/auth/forgot-password/send-otp` — Sends 6-digit email OTP; returns masked email
- `POST /api/v1/auth/forgot-password/verify-otp` — Validates OTP (5-attempt lockout)
- `POST /api/v1/auth/forgot-password/reset` — Resets password via verified OTP
- `POST /api/v1/auth/change-password` — Updates authenticated user password

### Dual-Gate Biometric Attendance (`/api/sessions`)
- `POST /api/sessions/{id}/verify-location` — Body `{ lat, lng, accuracyM, clientTimestamp, requestType }` -> validates geofence radius, GPS accuracy (`<= policy.maxGpsAccuracyMeters`, `500m` default), timestamp freshness, and active window separately; returns single-use `locationToken`
- `POST /api/sessions/{id}/liveness-challenge?requestType=CHECK_IN|CHECK_OUT` — Issues randomized 2-action challenge + single-use `challengeNonce`
- `POST /api/sessions/{id}/verify-face` (`multipart/form-data`) — Consumes tokens, runs liveness + strict 1:1 matching via FastAPI, computes check-in/out & policy flags (`late`, `earlyLeave`, `halfDay`, `workedMinutes`), records `VerificationTiming`, returns `SecureVerifyFaceResponse` with `timingsMs`

### Staff & Biometric Lifecycle (`/api/v1/staff`)
- `GET /api/v1/staff` *(ADMIN, TEACHER)* — Paginated list with search, department, active, allowlisted sort
- `POST /api/v1/staff` *(ADMIN)* — Create staff profile + optional face enrollment & consent
- `PUT /api/v1/staff/{staffId}` *(ADMIN)* — Update staff profile fields including `mobileNumber`
- `PATCH /api/v1/staff/{staffId}/status` *(ADMIN)* — Activate/deactivate account
- `POST /api/v1/staff/{staffId}/enroll-biometric` *(ADMIN)* — Enroll/retrain 1:1 face templates with consent tracking
- `DELETE /api/v1/staff/{staffId}/biometric` *(ADMIN)* — Securely delete employee face templates & revoke enrollment
- `GET /api/v1/staff/me/biometric-status` — Staff self-check of biometric enrollment state
- `POST /api/v1/staff/me/enroll-biometric` — Self-service biometric consent & template re-enrollment

### Attendance Sessions, Reports & Corrections
- `GET/POST /api/v1/attendance-sessions`, `GET /api/v1/attendance-sessions/active`, `PATCH /api/v1/attendance-sessions/{id}/close`
- `GET /api/v1/reports/attendance`, `GET /api/v1/reports/verification-logs`, `GET /api/v1/reports/attendance/export` (CSV)
- `PATCH /api/v1/attendance/{id}/correct` *(ADMIN, TEACHER)* — Audited manual override
- `POST /api/v1/attendance-corrections` — Staff submit correction request with reason
- `GET /api/v1/attendance-corrections/me` / `GET /api/v1/attendance-corrections` / `PATCH /api/v1/attendance-corrections/{id}/decision`

### Leaves, On-Duty & Holidays (`/api/v1`)
- `GET /api/v1/leaves/types`, `GET /api/v1/leaves/balances/me`, `GET /api/v1/leaves/balances/{staffId}` *(ADMIN, TEACHER)*
- `POST /api/v1/leaves` (`leaveTypeCode`, `startDate`, `endDate`, `halfDay`, `halfDaySession`, `reason`)
- `GET /api/v1/leaves/me`, `GET /api/v1/leaves`, `PATCH /api/v1/leaves/{id}/decision`
- `POST /api/v1/on-duty`, `GET /api/v1/on-duty/me`, `GET /api/v1/on-duty`, `PATCH /api/v1/on-duty/{id}/decision`
- `GET /api/v1/holidays`, `POST /api/v1/holidays` *(ADMIN)*, `DELETE /api/v1/holidays/{id}` *(ADMIN)*

### Organization, Policies, Salary & Performance (`/api/v1`)
- `GET/POST/PUT /api/v1/departments`, `GET/POST/PUT /api/v1/designations`
- `GET /api/v1/policies`, `PUT /api/v1/policies` *(ADMIN)*
- `GET /api/v1/salary/structures` *(ADMIN, TEACHER)*, `PUT /api/v1/salary/structures/{staffId}` *(ADMIN)*
- `POST /api/v1/salary/calculate?year=&month=&staffId=` *(ADMIN, TEACHER)*
- `GET /api/v1/salary/deductions?year=&month=`, `GET /api/v1/salary/deductions/me`
- `GET /api/v1/performance/timings` *(ADMIN, TEACHER)* — Recent stage-by-stage verification latencies and averages

---

## 2. Internal Python FastAPI Endpoints (Backend-Only via `X-Internal-Api-Key`)

### Model & Enrollment Service (`face-service/src/api.py`, `:8000`)
- `GET /health` *(public health check)*
- `POST /api/v1/verify` — Strict 1:1 verification against `expected_staff_id` / `enrolled_templates` (`VERIFIED`, `NOT_VERIFIED`, `NOT_ENROLLED`, `LOW_CONFIDENCE`)
- `POST /api/v1/predict` — Diagnostic prediction with quality/similarity gating
- `POST /api/v1/enroll` — Extracts embeddings (`save_raw_photos=False` default), updates `facenet_features.npz`, returns templates
- `POST /api/v1/retrain` — Retrains FaceNet SVM + centroids
- `DELETE /api/v1/biometrics/{staff_id}` — Removes employee embeddings & retrains

### Liveness & Sequence Service (`face-service/src/service_api.py`, `:8001`)
- `GET /health` *(public health check)*
- `POST /v1/verification/init` — Pre-checks employee enrollment status before capture
- `POST /v1/embed` / `POST /v1/embed-batch` — Face quality checks (frontal pose, ratio, blur, brightness) + 512-dim normalized embeddings
- `POST /v1/pose` — BlazeFace head pose estimation
- `POST /v1/analyze-sequence` — Temporal + multi-face + blink + parallax + passive anti-spoof + 1:1 matching + `timings_ms`
- `DELETE /v1/biometrics/{staff_id}` — Deletes biometrics for an employee

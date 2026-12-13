# GPS Accuracy Limit Update Report (500m Threshold)

**Project:** Staff Biometric & Geofencing Based Attendance System  
**Date:** 2026-12-10  
**Scope:** Raise the configured maximum GPS accuracy threshold from `100 m` to **`500 m`** across PostgreSQL/Flyway, Spring Boot configuration & validation services, and React UI components, while keeping distance calculation and accuracy validation as independent checks plus live location diagnostics.

---

## 1. Purpose
- On laptops/desktops without dedicated GNSS hardware (e.g., Windows Wi-Fi positioning reporting `±241 m` or `±300 m` at the campus location), a `100 m` accuracy limit blocked valid staff check-ins even at `0.0 m` distance.
- Increasing the configurable limit to **`500 m`** (`AttendancePolicy.maxGpsAccuracyMeters = 500.0`, `app.secure-attendance.max-accuracy-meters = 500.0`) allows realistic desktop Wi-Fi triangulation (`±241 m`, `±300 m`) and mobile GNSS readings inside the geofence radius to proceed while still rejecting coarse/unreliable fixes exceeding `500 m` (e.g., `±650 m` IP positioning) or non-positive accuracy values.

---

## 2. Files Updated
- **Database Migration & Config:**
  - `backend/src/main/resources/db/migration/V9__increase_max_gps_accuracy_500m.sql` — Sets default `max_gps_accuracy_meters` to `500.0` and upgrades `attendance_policies` rows `< 500.0` to `500.0`.
  - `backend/src/main/resources/application.yml`, `.env.example`, `.env`, `backend/.env` — Updated default `max-accuracy-meters` / `MAX_ALLOWED_GPS_ACCURACY_METERS` to `500.0`.
  - `backend/src/main/java/com/attendance/entity/AttendancePolicy.java` & `backend/src/main/java/com/attendance/secure/config/SecureAttendanceProperties.java` — Default `500.0`.
- **Backend Services:**
  - `backend/src/main/java/com/attendance/secure/service/GeofenceService.java` — Separates Distance Check (`<= permittedRadiusMeters`) and GPS Accuracy Check (`0 < accuracyM <= maxGpsAccuracyMeters`, default `500.0`).
  - `backend/src/main/java/com/attendance/secure/service/FaceVerificationService.java` — Returns active `maxAllowedAccuracyMeters` (`500.0`), `distanceCheckPassed`, `accuracyCheckPassed`, and `accuracyUnit = "metres"`.
  - `backend/src/main/java/com/attendance/service/AttendanceProcessingService.java` — Enforces separate distance check and `500.0 m` fallback accuracy limit.
  - `backend/src/main/java/com/attendance/service/AttendanceSessionService.java` — Accepts session center accuracy `<= 500.0 m` (such as `±241 m`) with zero warning, and flags/requires confirmation only above `maxGpsAccuracyMeters`.
- **Frontend:**
  - `frontend/src/utils/geolocation.js` — `DEFAULT_MAX_ACCURACY_METERS = 500`, multi-reading `watchPosition` capture (`450ms` idle settle), stale filtering, and provider/device diagnostics.
  - `frontend/src/components/GeoLocationTracker.jsx` — Displays `1. Distance Check` and `2. GPS Accuracy Check` (`PASS (±241.0m / ±500m)`), `Location Diagnostics`, and warns only when `> 500m`.
  - `frontend/src/components/LiveLivenessScanner.jsx`, `frontend/src/pages/AttendanceMarkingPage.jsx`, `frontend/src/pages/SessionManagementPage.jsx`, `frontend/src/pages/AdminOperationsPage.jsx` — Consistent `500 m` default synced from `AttendancePolicy.maxGpsAccuracyMeters`.
- **Tests:**
  - `backend/src/test/java/com/attendance/secure/SecureAttendanceTests.java`, `backend/src/test/java/com/attendance/service/AttendanceSessionServiceTest.java`, `frontend/src/tests/app.test.jsx`.

---

## 3. Observed Verification Results
- **Flyway V9 Dry-Run (`psql`):** `ALTER TABLE`, `UPDATE 1` -> `DEFAULT_CAMPUS_POLICY = 500` (`ROLLBACK` clean, exit `0`).
- **Frontend (`npm test` / Vitest):** **12 passed, 0 failed** (`±241m <= 500m` passes `Location Verified` & `GPS Ready`; `±650m > 500m` fails accuracy check independently; outside `250m` fails distance check).
- **Frontend Build (`npm run build`):** `vite build` succeeded in `4.06s`.
- **Backend (`mvn clean test`):** **34 passed, 0 failed, 0 skipped** (`BUILD SUCCESS`) — verifies `±241m`/`±300m` pass under `500m` limit, `±650m` fails separately on `accuracyCheckPassed`, outside `250m` fails on `distanceCheckPassed`, and `AttendanceSessionServiceTest` checks.

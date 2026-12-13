# CAMERA_AND_ATTENDANCE_BUGFIX_REPORT.md

**Date:** 2026-12-10  
**Project:** Staff Biometric and Geofencing Based Attendance System

---

## 1. Root Cause of Camera Failure (BUG 1)

1. **Broken Location Callback Prop (`AttendanceMarkingPage.jsx` -> `GeoLocationTracker.jsx`)**:
   - `AttendanceMarkingPage.jsx` passed `onLocationUpdate={...}` to `<GeoLocationTracker />`, while `GeoLocationTracker.jsx` only accepted `onLocationChange`. As a result, `userCoords` stayed `null` in `AttendanceMarkingPage`, keeping the scanner container disabled (`pointer-events-none`) and blocking camera initialization.
2. **Backend Blocking Before Camera Open & Hidden `<video>` Element (`LiveLivenessScanner.jsx`)**:
   - `startLiveScan()` previously invoked `navigator.mediaDevices.getUserMedia()` inside `Promise.all` concurrently with `secureAttendanceApi.verifyLocation(...)` and `createLivenessChallenge(...)`. When `verifyLocation` rejected (for example due to poor GPS accuracy `241.0m > 100.0m`), `Promise.all` threw immediately and `stopCamera()` terminated tracks before `video.srcObject` was ever attached or `video.play()` executed.
   - `<video>` also remained `hidden` during `preparing`, preventing live frame rendering prior to `scanning`.
3. **Missing Explicit Browser Camera States**:
   - Lacked separate UI states for `requesting_camera`, `camera_ready`, `permission_denied` (`NotAllowedError`), `camera_unavailable` (`NotFoundError` / `NotReadableError` / non-HTTPS context), and explicit track cleanup on `Stop Camera` or page unmount.

### Implemented Camera Fixes
- `GeoLocationTracker.jsx` accepts both `onLocationChange` and `onLocationUpdate`; `AttendanceMarkingPage.jsx` passes `onLocationChange` directly.
- `LiveLivenessScanner.jsx` keeps `<video>` mounted in the viewport, verifies `window.isSecureContext` and `navigator.mediaDevices.getUserMedia`, requests the webcam stream **first**, binds `video.srcObject = stream` + awaits `video.play()` + `video.videoWidth > 0` (`camera_ready`), and only then executes geofence verification, randomized liveness challenge, and real-time 6–8 frame capture.
- All `MediaStreamTrack`s are explicitly stopped via `releaseStreamOnly()` / `stopCamera()` on completion, error, `Stop Camera`, session change, or unmount (safe under `React.StrictMode`).

---

## 2. Root Cause of Duplicate / Premature `ABSENT` Records (BUG 2 & BUG 4)

1. **Pre-Populated Default `ABSENT` Rows on Session Creation (`AttendanceSessionService.java`)**:
   - `AttendanceSessionService.createSession()` pre-inserted `AttendanceRecord` rows with `status = ABSENT`, `verification_method = SYSTEM_DEFAULT`, and `marked_at = session.getStartTime()` for every active staff profile the moment an Admin/Teacher created a session.
   - Live inspection of PostgreSQL `attendance_db` confirmed 6 auto-generated `SYSTEM_DEFAULT` `ABSENT` rows (`id = 14..19`, all stamped `2026-12-10 02:58:00+05:30`) attached to active `"Testing Session 1"` (`session_id = 4`, still `ACTIVE` until `06:58:00+05:30`), even though no verification occurred or failed.
2. **Additional Backend Edge Bugs Discovered & Fixed During Verification**:
   - `AttendanceProcessingService.ensureAllowedForRequestType()` checked `status == PRESENT || MANUALLY_VERIFIED` *before* checking `checkOutAt != null`, returning `400 Bad Request` (`Cannot check out before checking in`) instead of `409 Conflict` when checking out twice after an early `HALF_DAY` check-out.
   - `PerformanceController.getRecentTimings()` lacked `@Transactional(readOnly = true)`, causing a `LazyInitializationException` on `VerificationTiming.staffProfile`.

### Implemented Attendance & Database Corrections
- Removed default `ABSENT` pre-population from `AttendanceSessionService.createSession()`. Opening a session or opening the attendance page creates **zero** attendance rows.
- Added `finalizeAbsenteesForEndedSession(AttendanceSession)` inside `AttendanceSessionService.autoExpireSessions()` (`@Scheduled`) so `ABSENT` rows (`marked_at = session.endTime`) are finalized **only after the session deadline has expired**, preserving existing `PRESENT` / `MANUALLY_VERIFIED` / `HALF_DAY` / `EXCUSED` records via `existsBySessionIdAndStaffProfileId` and DB unique constraint `uk_session_staff (session_id, staff_profile_id)`.
- Safely cleaned the 6 premature `SYSTEM_DEFAULT` `ABSENT` records (`session_id = 4`, active `Testing Session 1`) from PostgreSQL while preserving the genuine `PRESENT` record (`id = 1`, `EMP001`).
- Updated `AttendanceMarkingPage.jsx` to display explicit **`Pending Verification`** status badges when an active session has no finalized record yet, updated `SessionManagementPage.jsx` notices, and prevented duplicate submissions while scans run.

---

## 3. Root Cause & Fix for GPS Accuracy Validation (BUG 3)

- `GeofenceService.java` ignored configurable `AttendancePolicy.maxGpsAccuracyMeters` in PostgreSQL and only checked `SecureAttendanceProperties.maxAccuracyMeters`, while `GeoLocationTracker.jsx` previously marked `"In Perimeter"` even when browser accuracy was `±241.0m` (`> 100m`).
- **Fixes Applied**:
  - `GeofenceService.validateLocationWithinSession()` now resolves active `AttendancePolicy.maxGpsAccuracyMeters` (default `100.0m`), rejects null/`<= 0`/`> maxAccuracyMeters` with `400`/`GeofenceException`: *"GPS accuracy is too poor (±241.0m > max 100.0m). Please refresh GPS or move to an area with clearer signal."*
  - `GeoLocationTracker.jsx` and `AttendanceMarkingPage.jsx` enforce the fetched `maxGpsAccuracyMeters`, display `"GPS Accuracy Too Poor (±241.0m)"` / `"Low GPS Accuracy"`, and never mark location verified when accuracy exceeds the limit.
  - Also removed the leftover unused `simulateSessionCenterLocation` helper from `GeoLocationTracker.jsx`.

---

## 4. Files & APIs Modified

### Frontend
- [frontend/src/components/GeoLocationTracker.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/GeoLocationTracker.jsx) — Supported `onLocationChange`/`onLocationUpdate`, enforced `maxAccuracyMeters`, removed `simulateSessionCenterLocation`, clear low-accuracy warning.
- [frontend/src/components/LiveLivenessScanner.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/LiveLivenessScanner.jsx) — Camera-first `getUserMedia` initialization, visible mounted `<video>` (`srcObject` + `play()` + ready wait), explicit camera/permission/unavailable states, clean track disposal, `requestType` & `cameraCaptureMs`.
- [frontend/src/pages/AttendanceMarkingPage.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/pages/AttendanceMarkingPage.jsx) — Fixed `onLocationChange` prop, loaded active policy `maxGpsAccuracyMeters`, added `Pending Verification` session badge and GPS low-accuracy guidance banner.
- [frontend/src/pages/SessionManagementPage.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/pages/SessionManagementPage.jsx) — Updated session creation notices to reflect post-deadline absent finalization.
- [frontend/src/tests/app.test.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/tests/app.test.jsx) — Expanded to 7 Vitest + React Testing Library tests covering BUG 1–4.

### Backend & ML
- [backend/src/main/java/com/attendance/service/AttendanceSessionService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/service/AttendanceSessionService.java) — Removed premature `ABSENT` insertion on `createSession()`; added post-deadline `finalizeAbsenteesForEndedSession()` in `autoExpireSessions()`.
- [backend/src/main/java/com/attendance/secure/service/GeofenceService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/secure/service/GeofenceService.java) — Enforced `AttendancePolicy.maxGpsAccuracyMeters` cleanly.
- [backend/src/main/java/com/attendance/service/AttendanceProcessingService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/service/AttendanceProcessingService.java) — Fixed duplicate check-out `409 Conflict` check order after `HALF_DAY`.
- [backend/src/main/java/com/attendance/controller/PerformanceController.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/controller/PerformanceController.java) — Added `@Transactional(readOnly = true)` to avoid `LazyInitializationException` on `/api/v1/performance/timings`.
- [backend/src/test/java/com/attendance/service/AttendanceSessionServiceTest.java](file:///a:/SEM-VII/Project/Project/backend/src/test/java/com/attendance/service/AttendanceSessionServiceTest.java) — Verified 0 premature `ABSENT` rows on creation and post-expiry `ABSENT` finalization.
- [face-service/src/liveness.py](file:///a:/SEM-VII/Project/Project/face-service/src/liveness.py) — Calibrated `CONTINUITY_MIN` default (`0.70`) and pitch filtering so valid tilted head challenges do not trigger false `IDENTITY_CHANGED`.

### Database Actions
- Cleaned 6 premature `SYSTEM_DEFAULT` `ABSENT` records from `attendance_records` on active `"Testing Session 1"` (`session_id = 4`); preserved genuine `PRESENT` record (`id = 1`, `EMP001`).

---

## 5. Tests Performed & Actual Observed Results

| Suite / Scenario | Tool / Method | Observed Result |
|---|---|---|
| Python ML & FastAPI suite | `pytest -q` | **45 passed, 0 failed** (`19.90s`) |
| Spring Boot backend suite | `mvn clean test -q` | **31 passed, 0 failed, 0 skipped** (`38s`) |
| Frontend UI/Bugfix suite (Vitest + RTL) | `npm test` | **7 passed, 0 failed** (`3.65s`): Light theme, Pagination, `241m` GPS accuracy rejection, GPS permission error, real webcam `srcObject` + `play()` + track stop, camera `NotAllowedError` & `NotFoundError`, `StrictMode` open with `Pending Verification` and 0 `verifyFace`/`mark` calls |
| Frontend production bundle | `npm run build` | **Succeeded** (`1972` modules in `2.61s`) |
| Live E2E Stack (`:5173 -> :8080 -> :8001/:8000 -> PostgreSQL 18`) | `run_e2e_mark_test.ps1` | Session creation -> **0** premature `ABSENT` rows; `241.0m` GPS accuracy -> **HTTP `400`** rejected; Impostor (`Aditya` -> `sujay` `EMP004`) -> **HTTP `422 NOT_VERIFIED`** with **0** `ABSENT` rows created; Genuine `CHECK_IN` (`sujay` `EMP004`) -> **HTTP `201 VERIFIED`** (`serverTotalMs=400ms`, `totalMs=2150ms`); Duplicate `CHECK_IN` -> **HTTP `409 Conflict`**; Genuine `CHECK_OUT` -> **HTTP `201 VERIFIED`** (`serverTotalMs=371ms`, `totalMs=2121ms`); Duplicate `CHECK_OUT` -> **HTTP `409 Conflict`**; Reports API & Performance Telemetry API -> **HTTP `200`** (`avgTotalMs=2164.3ms`) |

---

## 6. Remaining Operational Notes
- Physical webcam hardware capture was verified with mocked `MediaDevices` / `HTMLVideoElement` in `jsdom` (headless test environment) and full live JPEG sequence submission across Vite -> Spring Boot -> FastAPI -> PostgreSQL; browser visual preview should be spot-checked once in your local browser after running `.\run-all.cmd` (old pre-fix background processes on ports `8000`/`8001`/`8080` from `02:52 AM` were stopped during verification).
- Multi-tab concurrency and network retry idempotency rely on Spring Boot single-use token consumption (`VerificationTokenService`), `@Transactional` guards, and PostgreSQL unique constraint `uk_session_staff (session_id, staff_profile_id)`.

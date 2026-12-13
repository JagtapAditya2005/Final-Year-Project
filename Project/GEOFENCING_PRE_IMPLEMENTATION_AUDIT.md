# BioFence Geofencing & GPS Pre-Implementation Audit

**Date:** 2026-12-10  
**Scope:** Full Phase 1 audit of React frontend, Spring Boot 3.3.4 backend, and PostgreSQL schema/Flyway migrations covering GPS acquisition, timestamps, horizontal accuracy (`±500000.0m` investigation), Haversine distance, boundary logic, security, and attendance entry points.

---

## 1. Audited Components

### Frontend (`frontend/src/`)
- `utils/geolocation.js` — Browser Geolocation wrapper (`acquireBestGpsReading`, `isGpsReadingFresh`, `calculateHaversineMeters`, `normalizePosition`)
- `components/GeoLocationTracker.jsx` — GPS acquisition UI, perimeter check card, diagnostics panel
- `pages/AttendanceMarkingPage.jsx` — Main staff attendance page (Note: `SecureMarkAttendancePage.jsx` does not exist in `frontend/src/pages/`; `App.jsx` routes `'attendance'` directly to `AttendanceMarkingPage`)
- `components/LiveLivenessScanner.jsx` — Pre-camera GPS guard & `/verify-location` trigger
- `pages/SessionManagementPage.jsx` — Admin session center coordinate capture
- `pages/AdminOperationsPage.jsx` — Institutional policy UI (`maxGpsAccuracyMeters`)
- `services/secureAttendanceApi.js` & `services/api.js` — REST clients (`/sessions/{id}/verify-location` & legacy `/attendance/mark`)

### Backend (`backend/src/main/`)
- `secure/controller/SecureSessionController.java` (`POST /api/sessions/{id}/verify-location`, `/verify-face`)
- `controller/AttendanceSessionController.java` (`POST /api/v1/attendance-sessions`)
- `controller/AttendanceController.java` (`POST /api/v1/attendance/mark`)
- `common/HaversineDistanceCalculator.java`
- `secure/service/GeofenceService.java`
- `secure/service/FaceVerificationService.java`
- `secure/service/VerificationTokenService.java`
- `service/AttendanceSessionService.java`
- `service/AttendanceProcessingService.java`
- `secure/config/SecureAttendanceProperties.java`
- `entity/AttendancePolicy.java`, `entity/VerificationAttempt.java`, `dto/SessionDtos.java`, `dto/AttendanceDtos.java`, `secure/dto/VerificationDtos.java`
- Flyway migrations `V8__session_gps_metadata.sql`, `V9__increase_max_gps_accuracy_500m.sql`

---

## 2. 16-Point Audit Findings & Root Causes

| # | Audit Check | Current Finding | Severity |
| :--- | :--- | :--- | :--- |
| 1 | **Where browser GPS coordinates are obtained** | `utils/geolocation.js` uses `navigator.geolocation.watchPosition` (falling back to `getCurrentPosition`) with `enableHighAccuracy: true, maximumAge: 0`. However, desktop Windows/browser sessions often resolve via Wi-Fi or IP geolocation (`500000m`), not GNSS hardware. | Medium |
| 2 | **Whether cached coordinates are reused** | `geolocation.js` sets `maxStaleMs = 60000` (60s) in `acquireBestGpsReading` and `DEFAULT_MAX_GPS_AGE_MS = 120000` (120s) for `isGpsReadingFresh`. On the backend, `maxTimestampSkewSeconds = 120` accepts coordinates up to **2 minutes old**. Too stale for live attendance verification (Phase 3 target: preferred 0–10s, max 15s). | High |
| 3 | **GPS timestamp calculations & invalid timestamp bug** | **CRITICAL BUG** in `geolocation.js` (`normalizePosition`, line 109): `const timestamp = Number.isFinite(rawTs) && rawTs > 0 ? rawTs : nowMs;` — if the browser returns an invalid, missing, or `<= 0` `position.timestamp`, it silently fabricates `Date.now()` instead of rejecting the fix! Also future timestamps (`rawTs > nowMs`) are not rejected in `normalizePosition` (`nowMs - rawTs > maxStaleMs` allows arbitrary future timestamps on client). | High |
| 4 | **Whether accuracy is correctly read in metres & source of `±500000.0m`** | `position.coords.accuracy` is read directly in metres with no unit multiplier bug in app code. **`±500000.0m` root cause:** On desktop browsers without Wi-Fi/GNSS fix (e.g., Windows IP location provider `PositionSource.IPAddress`), the OS literally reports `coords.accuracy = 500000` (500 km). Because `normalizePosition` only rejects `accuracy <= 0` with no upper physical-plausibility limit and `GeoLocationTracker.jsx` displays `±${accuracy.toFixed(1)}m` in non-blocking diagnostic mode, `±500000.0m` renders directly and isn't blocked! | Critical |
| 5 | **Lat/Lng swapping** | Checked frontend (`coords.latitude`, `coords.longitude` -> `lat`, `lng`), DTOs (`VerifyLocationRequest.lat/lng`, `MarkAttendanceRequest.latitude/longitude`), and `HaversineDistanceCalculator(centerLat, centerLon, clientLat, clientLon)`. No coordinate swap found. | Pass |
| 6 | **Coordinate rounding/truncation** | `SessionManagementPage.jsx` formats displayed input strings to `.toFixed(6)` (~0.11m precision), while `GeoLocationTracker.jsx` and Spring Boot pass full IEEE-754 `double` precision to `HaversineDistanceCalculator`. Display rounding does not break calculation. | Pass |
| 7 | **Frontend-to-backend coordinate mapping** | `secureAttendanceApi.verifyLocation` maps `{ lat, lng, accuracyM, clientTimestamp, requestType }` matching `VerifyLocationRequest`. Legacy `api.attendance.mark` maps `{ sessionId, latitude, longitude, accuracyMeters, ... }` without `clientTimestamp`. | Partial |
| 8 | **Java DTO serialization & field names** | `VerifyLocationRequest` uses `lat`, `lng`, `accuracyM`, `clientTimestamp`, `requestType`. `VerifyLocationResponse` uses `distanceMeters`, `accuracyMeters`, `maxAllowedAccuracyMeters`, `distanceCheckPassed`, `accuracyCheckPassed`, `locationTimestampMs`. Missing boundary decision fields (`geofenceDecision`, `nearestPossibleDistanceMeters`, `farthestPossibleDistanceMeters`, `locationAgeMs`, `qualityCategory`). | Medium |
| 9 | **Whether GPS accuracy is passed to Spring Boot** | Yes, `accuracyM` is sent to `/verify-location` and `accuracyMeters` is sent to `/attendance/mark`. | Pass |
| 10 | **Whether backend validates accuracy** | **CRITICAL BUG:** Both `GeofenceService.validateLocationWithinSession` and `AttendanceProcessingService.markAttendance` currently hardcode `accuracyCheckPassed = true` and **ignore `accuracyM`/`accuracyMeters`**! Missing, `NaN`, `Infinity`, `<= 0`, physically implausible (`500000m`), and `> maxAccuracyMeters` readings all pass backend accuracy check! Meanwhile `AttendancePolicy.maxGpsAccuracyMeters` & `SecureAttendanceProperties.maxAccuracyMeters` default to `500.0m` instead of configurable `50.0m`. | Critical |
| 11 | **Haversine implementation & Earth radius** | `HaversineDistanceCalculator.java` uses `R = 6371000.0` m, `Math.toRadians`, clamps `a` to `[0, 1]`, uses `2 * Math.atan2(sqrt(a), sqrt(1-a))`. Minor gap: explicit `Double.isFinite(lat/lon)` clarity (though range check catches NaN/Inf) and missing International Date Line unit test. | Minor |
| 12 | **Session coordinates used in distance calculation** | `GeofenceService` uses `session.getCenterLatitude()`, `session.getCenterLongitude()`, `session.getPermittedRadiusMeters()` directly from the loaded JPA entity. | Pass |
| 13 | **DB session coordinates loaded cleanly** | `AttendanceSession` table stores actual `center_latitude`, `center_longitude`, `center_accuracy_meters`, `permitted_radius_meters` (verified in PostgreSQL: session `17` at `18.740579, 73.872428`, radius `250m`). | Pass |
| 14 | **Stale state / React closures submitting old coordinates** | **BUG FOUND:** In `GeoLocationTracker.jsx` lines 55–80, clicking `Refresh GPS` sets local `loading = true` **without invoking `onLocationChange(null, null)`**. Thus `AttendanceMarkingPage.userCoords` retains the *previous* reading until acquisition completes, allowing `LiveLivenessScanner` to submit stale previous coordinates mid-refresh! Furthermore, `AttendanceMarkingPage.jsx` line 27 has `if (!lat1 || !lon1 ...)` which fails if `lat` or `lon` is `0.0` (falsy in JS). | High |
| 15 | **Multiple simultaneous GPS requests** | `GeoLocationTracker.jsx` & `SessionManagementPage.jsx` cancel `activeGpsRef.current` before starting a new `acquireBestGpsReading`, and `Refresh GPS` button is `disabled={loading}`. Good baseline, though `LiveLivenessScanner` does not double-check whether `GeoLocationTracker` is mid-refresh. | Low |
| 16 | **Single shared geofencing algorithm across frontend pages & backend entry points** | **INCONSISTENT / DUPLICATED:** (a) Frontend: `AttendanceMarkingPage.jsx` implements its own duplicate `calculateHaversineDistance`, `isInsideZone`, `isLocationVerified` separate from `GeoLocationTracker.jsx` and `utils/geolocation.js` (and `SecureMarkAttendancePage.jsx` does not exist — routing goes directly to `AttendanceMarkingPage`). (b) Backend: `/api/v1/attendance/mark` lacks `@PreAuthorize`, lacks `clientTimestamp`, lacks `locationToken`, and ignores accuracy/liveness compared to `/api/sessions/{id}/verify-location` + `/verify-face`. (c) Neither frontend nor backend implements accuracy-aware 3-state geofencing (`D + A <= R`, `D - A > R`, `UNCERTAIN`). | Critical |

### Additional Audit Gaps (Phases 7, 10, 11)
- **No Accuracy-Aware Boundary Handling (`D ± A vs R`):** System uses point-in-circle `D <= R`, approving edge cases where true user position (`D - A` to `D + A`) could lie far outside the geofence radius `R`.
- **No Multi-Reading Jump / Stability Analysis:** `acquireBestGpsReading` picks lowest `accuracy` even if coordinates jump hundreds of metres between samples within 2 seconds.
- **No Rate Limiting or Impossible-Travel Jump Detection:** Backend `verify-location` has no per-user rate limit or velocity/jump anomaly check against recent `VerificationAttempt` coordinates.
- **Configurable Policy Columns Missing:** `attendance_policies` lacks admin-configurable columns for `max_location_age_seconds`, `gps_acquisition_timeout_ms`, `gps_sample_count`, `min_location_stability_meters`, and `max_location_retries`.

---

## 3. Proposed Repair Plan (Phases 3–14)

1. **Database & Policy Configuration (Flyway V10):** Non-destructive `ALTER TABLE attendance_policies` setting `max_gps_accuracy_meters` default to `50.0` (`>= 50m` conservative baseline for 250m campus geofence, admin-editable at runtime) and adding `max_location_age_seconds` (`15`), `gps_acquisition_timeout_ms` (`20000`), `gps_sample_count` (`4`), `min_location_stability_meters` (`35.0`), and `max_location_retries` (`3`).
2. **Backend Math, Boundary & Security:**
   - Enhance `HaversineDistanceCalculator` with `evaluateGeofence(centerLat, centerLon, clientLat, clientLon, accuracyMeters, radiusMeters)` returning `DEFINITELY_INSIDE` (`D + A <= R`), `DEFINITELY_OUTSIDE` (`D - A > R`), or `UNCERTAIN` (`D - A <= R < D + A`), plus finite/plausible coordinate & accuracy validators and `MAX_PLAUSIBLE_ACCURACY_METERS = 50000.0` (blocking Windows `500000m` GeoIP garbage).
   - Upgrade `GeofenceService` & `VerificationDtos` to enforce: timestamp freshness (`<= 15s` configurable, rejecting invalid/future timestamps), accuracy bounds (`0 < accuracy <= min(policyMax, 50000)` with quality tiers `EXCELLENT`/`GOOD`/`MODERATE`/`POOR`), 3-state boundary decision (`UNCERTAIN` returns structured retry response without issuing a token!), rate limiting, and suspicious velocity/jump detection across recent attempts.
   - Secure legacy `/api/v1/attendance/mark` (`@PreAuthorize`, require secure token when `secureAttendance.enabled=true`, validate accuracy/geofence when disabled for compatibility).
3. **Frontend Acquisition & Unified UI:**
   - Rebuild `geolocation.js` + shared `evaluateGeofenceStatus()` helper used identically by `GeoLocationTracker.jsx`, `AttendanceMarkingPage.jsx`, `SessionManagementPage.jsx`, and `LiveLivenessScanner.jsx`: `enableHighAccuracy: true, maximumAge: 0, timeout: 20000`, strict epoch-ms timestamp rejection, `> 50000m` physical implausibility detection (`±500000.0m` explained & rejected as coarse IP positioning), 3–5 sample stabilization with inter-sample jump check & wraparound-safe centroid/best selection, quality badges (`0-15m Excellent`, `15-30m Good`, `30-50m Moderate`, `>50m Poor`), and 3-state boundary display (`Inside`, `Outside`, `Uncertain — Retry`).
   - Clear parent `userCoords` immediately when `Refresh GPS` begins so stale closures cannot submit old coordinates.
4. **Comprehensive Unit & Integration Tests + Full Documentation Reports.**

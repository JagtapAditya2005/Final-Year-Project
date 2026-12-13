# BioFence Geofencing & GPS Implementation Report

**Date:** 2026-12-10  
**Project:** Staff Biometric and Geofencing Based Attendance System (BioFence)

---

## 1. Overview of Repairs

All repairs were implemented inside the existing React 18 + Vite + Tailwind CSS frontend, Spring Boot 3.3.4 backend, and PostgreSQL/Flyway schema without rebuilding the project or disturbing existing biometric face/liveness security.

---

## 2. Modified & Added Files

| Layer | File | Summary of Changes |
| :--- | :--- | :--- |
| **Database** | [V10__accuracy_aware_geofencing_policy.sql](file:///a:/SEM-VII/Project/Project/backend/src/main/resources/db/migration/V10__accuracy_aware_geofencing_policy.sql) | Restored `50.0m` default `max_gps_accuracy_meters`; added `max_location_age_seconds` (`15`), `gps_acquisition_timeout_ms` (`20000`), `gps_sample_count` (`4`), `min_location_stability_meters` (`35.0`), `max_location_retries` (`3`). |
| **Backend Math** | [HaversineDistanceCalculator.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/common/HaversineDistanceCalculator.java) | Added `Double.isFinite` checks, `MAX_PLAUSIBLE_ACCURACY_METERS = 50000.0`, `GeofenceDecision` (`DEFINITELY_INSIDE`, `DEFINITELY_OUTSIDE`, `UNCERTAIN`), `evaluateGeofence()`, `validateAccuracy()`, `classifyAccuracyQuality()`. |
| **Backend Policy & Config** | [AttendancePolicy.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/entity/AttendancePolicy.java), [AttendancePolicyService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/service/AttendancePolicyService.java), [SecureAttendanceProperties.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/secure/config/SecureAttendanceProperties.java), [application.yml](file:///a:/SEM-VII/Project/Project/backend/src/main/resources/application.yml), [application-test.yml](file:///a:/SEM-VII/Project/Project/backend/src/main/resources/application-test.yml) | Updated defaults (`50.0m` max accuracy, `15s` max location age, `5s` future skew, `50,000m` plausibility cap, rate limit `20/min`, max jump speed `100 m/s`) and admin policy persistence. |
| **Backend Geofencing & Security** | [GeofenceService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/secure/service/GeofenceService.java), [FaceVerificationService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/secure/service/FaceVerificationService.java), [GeofenceException.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/exception/GeofenceException.java), [GlobalExceptionHandler.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/common/GlobalExceptionHandler.java), [VerificationDtos.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/secure/dto/VerificationDtos.java) | Enforced freshness (`<= 15s`), future-skew (`<= 5s`), accuracy (`0 < A <= 50m`, `<= 50,000m`), 3-state boundary evaluation, per-user rate limiting, suspicious location-jump detection, and structured boundary/quality response fields. |
| **Legacy Entry Point** | [AttendanceController.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/controller/AttendanceController.java), [AttendanceProcessingService.java](file:///a:/SEM-VII/Project/Project/backend/src/main/java/com/attendance/service/AttendanceProcessingService.java) | Added `@PreAuthorize` and enforced identical accuracy + `evaluateGeofence()` checks in `markAttendance()`. |
| **Frontend GPS & Geofence** | [geolocation.js](file:///a:/SEM-VII/Project/Project/frontend/src/utils/geolocation.js) | Rebuilt with `enableHighAccuracy: true`, `maximumAge: 0`, `timeout: 20000`, strict epoch-ms validation, `>50,000m` rejection, deduplication, jump/stability filtering, `classifyAccuracyQuality()`, and shared `evaluateGeofenceStatus()`. |
| **Frontend UI** | [GeoLocationTracker.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/GeoLocationTracker.jsx), [AttendanceMarkingPage.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/pages/AttendanceMarkingPage.jsx), [LiveLivenessScanner.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/LiveLivenessScanner.jsx), [SessionManagementPage.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/pages/SessionManagementPage.jsx) | Unified all geofence checks on `evaluateGeofenceStatus()`, cleared `userCoords` immediately on `Refresh GPS`, added quality & 3-state boundary badges, removed duplicate Haversine code. |
| **Tests** | [HaversineDistanceCalculatorTest.java](file:///a:/SEM-VII/Project/Project/backend/src/test/java/com/attendance/common/HaversineDistanceCalculatorTest.java), [AttendanceProcessingServiceTest.java](file:///a:/SEM-VII/Project/Project/backend/src/test/java/com/attendance/service/AttendanceProcessingServiceTest.java), [SecureAttendanceTests.java](file:///a:/SEM-VII/Project/Project/backend/src/test/java/com/attendance/secure/SecureAttendanceTests.java), [app.test.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/tests/app.test.jsx) | Added unit & integration tests for Haversine, Date Line crossing, 3-state boundary decisions, `500000m` rejection, stale/future timestamps, token replay, and unmount cleanup. |

---

## 3. Mathematical Formulas & Decision Policy

- **Haversine Great-Circle Distance (WGS84 mean radius $R = 6{,}371{,}000\text{ m}$):**
  $$a = \sin^2\left(\frac{\Delta\phi}{2}\right) + \cos(\phi_1)\cos(\phi_2)\sin^2\left(\frac{\Delta\lambda}{2}\right), \quad c = 2\,\text{atan2}\left(\sqrt{a}, \sqrt{1-a}\right), \quad d = R \cdot c$$
  with $a$ clamped to $[0, 1]$ and coordinates validated for finiteness and range ($\phi \in [-90, 90]$, $\lambda \in [-180, 180]$).
- **Accuracy-Aware 3-State Geofence Decision** (distance $D$, horizontal accuracy $A$, permitted radius $R$):
  - $\text{nearest} = \max(0, D - A)$, $\text{farthest} = D + A$
  - `DEFINITELY_INSIDE`: $D + A \le R$
  - `DEFINITELY_OUTSIDE`: $D - A > R$
  - `UNCERTAIN`: $D - A \le R < D + A$ (blocks token issuance and prompts fresh GPS retry)

---

## 4. Known Limitations

- **Browser Geolocation Trust Model:** W3C Geolocation API coordinates originate from the client browser/OS and are not cryptographic proof of physical location. Server-side validation, single-use session-bound `locationToken`s, rate limiting, jump detection, and biometric anti-spoofing mitigate but cannot mathematically eliminate client-level OS/browser GPS spoofing.
- **Desktop Hardware Without GNSS:** Desktops/laptops without GPS hardware or nearby Wi-Fi BSSID databases may fall back to coarse IP location (`±500000m`), which BioFence now explicitly rejects rather than silently accepting.

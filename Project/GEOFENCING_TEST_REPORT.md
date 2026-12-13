# BioFence Geofencing & GPS Test Report

**Date:** 2026-12-10  
**Project:** Staff Biometric and Geofencing Based Attendance System (BioFence)

---

## 1. Automated Backend Test Results (`mvn test`)

**Command:** `cd backend; mvn test`  
**Result:** **BUILD SUCCESS** — **38 tests run, 0 failures, 0 errors, 0 skipped** (22.99 s)

| Test Suite | Tests | Passed | Coverage Summary |
| :--- | :---: | :---: | :--- |
| `HaversineDistanceCalculatorTest` | 7 | 7 | Identical coords, nearby coords, far coords, Pune–Mumbai reference (~120.1 km), International Date Line crossing (~222.4 m), `NaN`/`Infinity`/out-of-range rejection, 3-state `evaluateGeofence` (`DEFINITELY_INSIDE`, `UNCERTAIN`, `DEFINITELY_OUTSIDE`), `500000m` rejection, quality classification |
| `SecureAttendanceTests` | 6 | 6 | `/verify-location` inside (`DEFINITELY_INSIDE`), boundary overlap (`UNCERTAIN` + `retryRecommended=true`), outside (`DEFINITELY_OUTSIDE`), `>50m` poor accuracy rejection, `500000m` implausible rejection, missing accuracy rejection, future/stale timestamp rejection, single-use `locationToken` replay protection, passive CNN face verification & check-in/check-out persistence |
| `AttendanceProcessingServiceTest` | 8 | 8 | Legacy `/mark` happy path, ABSENT->PRESENT update, department mismatch, missing/`500000m`/`120m` accuracy rejection, outside geofence, biometric mismatch |
| `AttendanceSessionServiceTest` | 4 | 4 | Session creation, radius/coordinate validation, active sessions, expiration |
| `AuthIntegrationTest` | 6 | 6 | JWT authentication & role guards |
| `LeaveSalaryWorkflowTests` | 2 | 2 | Leave & salary deduction workflow |
| `StaffServiceTest` | 5 | 5 | Staff biometric enrollment & templates |

---

## 2. Automated Frontend Test & Production Build Results

**Command:** `cd frontend; npm test -- --run`  
**Result:** **13 tests passed (13/13)** in `src/tests/app.test.jsx` (3.08 s)

**Command:** `cd frontend; npm run build`  
**Result:** **vite build succeeded** (`dist/index.html`, `dist/assets/index-BghLl-wy.css`, `dist/assets/index--XM6XOft.js`)

| Test Coverage | Outcome |
| :--- | :--- |
| `GeoLocationTracker` accuracy-aware geofence (`±25m` pass, `±120m` `Location accuracy insufficient`) | Passed |
| `GeoLocationTracker` permission denied & absence of `Simulate Campus GPS` controls | Passed |
| `GeoLocationTracker` `INSIDE`, `OUTSIDE`, `UNCERTAIN` boundary overlap, and `clearWatch` unmount cleanup | Passed |
| `acquireBestGpsReading` multi-reading selection (`watchPosition` with `enableHighAccuracy: true, maximumAge: 0`) | Passed |
| `acquireBestGpsReading` rejection of stale (`>15s`), invalid-timestamp (`0`), `500000m` GeoIP, timeout, and unavailable errors | Passed |
| `AttendanceMarkingPage` StrictMode render, policy load (`50m`, `15s`), `GPS Ready` state | Passed |
| `LiveLivenessScanner` stale GPS rejection before camera access, end-to-end passive capture, SPOOF rejection | Passed |
| `SessionManagementPage` GPS lock & session creation | Passed |

---

## 3. Real Device & Browser Verification Checklist (Phase 13)

> [!NOTE]
> Physical mobile/desktop field tests across campus locations require live hardware GPS/Wi-Fi sensors and were not executed in this automated environment. Record actual measurements below during campus field testing:

| # | Scenario | Device / Browser | Reported Lat/Lng | Accuracy (m) | Distance (m) | Decision / Outcome |
| :---: | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | Physically inside campus (outdoor) | — | — | — | — | Pending field test |
| 2 | Physically outside campus | — | — | — | — | Pending field test |
| 3 | Near geofence boundary (~240m) | — | — | — | — | Pending field test |
| 4 | Indoor location (degraded GNSS) | — | — | — | — | Pending field test |
| 5 | GPS disabled / Permission denied | — | — | — | — | Pending field test |
| 6 | Desktop Windows IP fallback (`500000m`) | — | — | — | — | Pending field test |
| 7 | Refresh GPS after moving / stale cache | — | — | — | — | Pending field test |

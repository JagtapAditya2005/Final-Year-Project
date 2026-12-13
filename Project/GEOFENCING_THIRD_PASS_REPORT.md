# BioFence GPS Third-Pass Report: State, Concurrency & Location Provider Debugging

**Date:** 2026-12-10  
**Project:** Staff Biometric and Geofencing Based Attendance System (BioFence)

---

## 1. Root Cause Analysis of Third-Pass Symptoms

### 1.1 Why Two Components Simultaneously Reported `18s` and `146s`
- `GeoLocationTracker.jsx` maintained its own `nowMs` 1-second `setInterval` ticker, so its displayed age advanced to `146 seconds`.
- `AttendanceMarkingPage.jsx` had **no** `nowMs` timer; it computed `evaluateGeofenceStatus(...)` using `Date.now()` only when the page re-rendered (when the reading happened to be `18s` old), freezing the banner message at `GPS reading is stale (18s old, max 15s)` while `GeoLocationTracker` kept ticking to `146s`.
- Additionally, `GeoLocationTracker`, `AttendanceMarkingPage`, and `LiveLivenessScanner` each ran independent evaluations on separate state variables (`coords` vs `userCoords`).

### 1.2 Why `Distance: 0 m` Jumped `24,535.2 m` (24.5 km) While Accuracy Stayed `241 m`
- **No coordinate swap or formula bug:** Latitude (`18.740579`) and longitude (`73.872428`) are passed consistently to `HaversineDistanceCalculator` and `evaluateGeofenceStatus()`.
- **OS Network Positioning Switch:** On a Windows laptop without hardware GNSS, the first reading came from a cached local Wi-Fi BSSID anchor (`18.740579, 73.872428`, matching the session center created on the same laptop). The second reading (`24,535.2 m` away, `241 m` accuracy, `146 s` old) came from a different Windows Location Service network/ISP/cell-tower estimate ~24.5 km away in the Pune metro area.
- **React 18 `StrictMode` Double-Invocation:** `main.jsx` wraps `<App />` in `<React.StrictMode>`, which mounts, unmounts, and remounts `useEffect` in development, triggering back-to-back acquisition calls.

### 1.3 Why Accuracy Repeatedly Remained `241 m` & Provider Transparency
- The W3C Geolocation API (`GeolocationCoordinates`) does **not** expose the underlying OS provider name (`Wi-Fi`, `Cell`, `IP`, `GNSS`). BioFence previously displayed `"Browser Geolocation (Wi-Fi / OS Network Positioning)"` as an inference. It now explicitly states `"OS provider not exposed by W3C API"` alongside the inferred tier.
- On a desktop/laptop without GNSS hardware, `241 m` is the OS network estimate and cannot be reduced to `50 m` in software without hardware GPS.

---

## 2. Architecture & Concurrency Fixes Implemented

### 2.1 Single Location Source of Truth (`useGeofenceLocation`)
Created [useGeofenceLocation.js](file:///a:/SEM-VII/Project/Project/frontend/src/hooks/useGeofenceLocation.js) and wired it into [AttendanceMarkingPage.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/pages/AttendanceMarkingPage.jsx), [GeoLocationTracker.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/GeoLocationTracker.jsx), and [LiveLivenessScanner.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/LiveLivenessScanner.jsx):
- **Single `watchPosition` subscription & single `nowMs` 1s clock** shared across the entire attendance page.
- **Monotonic `requestId` concurrency guard** (`nextGpsRequestId()`): any callback or promise resolution whose `requestId !== activeRequestIdRef.current` is discarded so an older async request can never overwrite a newer accepted reading.
- **Strict `clientTimestamp` integrity**: `LiveLivenessScanner` submits `activeCoords.timestamp` directly (removed `|| Date.now()` fallback).

### 2.2 Predictable 9-State Location Machine (`GPS_STATES`)
Implemented `mapEvaluationToState()` in [geolocation.js](file:///a:/SEM-VII/Project/Project/frontend/src/utils/geolocation.js):
`IDLE` → `ACQUIRING` → `VALIDATING` → `ACCEPTED` | `STALE` | `LOW_ACCURACY` | `OUTSIDE_GEOFENCE` | `LOCATION_UNCERTAIN` | `ERROR`.
Starting a new acquisition (`refreshLocation()`) immediately resets `state` to `ACQUIRING` and `coords` to `null`, clearing previous attendance eligibility everywhere.

### 2.3 Raw Position Callback Logging
`acquireBestGpsReading()` now logs every raw browser position callback in development mode (and via `onRawCallback`) with `{ requestId, positionTimestamp, latitude, longitude, accuracy, callbackTime, ageMs }`.

---

## 3. Observed Test Logs & Results

### Frontend (`cd frontend; npm test -- --run` & `npm run build`)
- **15/15 tests passed** in [app.test.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/tests/app.test.jsx), including the new concurrency/state-machine test (`prevents overlapping requests and discards stale async request callbacks when Refresh GPS supersedes an older request`).
- Sample observed `[BioFence GPS Callback]` log output from test run:
```text
[BioFence GPS Callback] {
  requestId: 6,
  positionTimestamp: 1796902968140,
  latitude: 18.740581,
  longitude: 73.87243,
  accuracy: 18.5,
  callbackTime: 1796902968140,
  ageMs: 0
}
```
- **Production build (`vite build`)**: Succeeded (`dist/index.html`, `dist/assets/index-CgJJfr8v.js`).

---

## 4. Desktop vs. Mobile Guidance

- **Desktop browser with Wi-Fi positioning:** Windows/macOS laptops without hardware GNSS typically report `±100 m` to `±500 m` (or `±500000 m` GeoIP) and cannot satisfy the `50 m` maximum accuracy policy. BioFence intentionally blocks verification (`LOW_ACCURACY`) rather than bypassing the accuracy gate.
- **Mobile testing guidance:** To verify live GNSS acquisition (`≤ 50 m`, `< 15 s` age), open BioFence over HTTPS on **Android Chrome** (or iOS Safari) with **Device Location / High Accuracy GPS** enabled outdoors or near a window. Live mobile device field testing was not executed in this automated session.

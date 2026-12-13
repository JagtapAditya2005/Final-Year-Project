# BioFence GPS Acquisition Second-Pass Debugging Report

**Date:** 2026-12-10  
**Project:** Staff Biometric and Geofencing Based Attendance System (BioFence)

---

## 1. Root Cause Investigation of Observed Diagnostics

The user's second-pass diagnostic snapshot showed:
- `Latitude: 18.740579`, `Longitude: 73.872428`, `Distance: 0.0 m`
- `GPS accuracy: 241 m` (vs `Maximum accuracy: 50 m`)
- `Location age: 864 seconds` (vs `Maximum location age: 15 seconds`)
- `Device: Laptop/Desktop Browser`, `Provider: Wi-Fi / OS Network Positioning`, `Samples: 1 fix`

### Root Causes Identified
1. **Why only 1 sample was collected (`Samples: 1 fix`):**  
   In [geolocation.js](file:///a:/SEM-VII/Project/Project/frontend/src/utils/geolocation.js), `acquireBestGpsReading()` had `idleSettleMs = 600` and started `idleTimer` immediately on the **first** sample. Whenever `watchPosition()` did not emit a second sample within 600 ms (normal on desktop Wi-Fi positioning and cold GNSS), `idleTimer` resolved the acquisition prematurely with only `1` sample.
2. **Why an 864-second-old reading appeared & `Refresh GPS` did not force a newer reading:**  
   - Once a reading was acquired and held in React state, `nowMs` ticked forward every second, aging the reading to 864 seconds. While `evaluateGeofenceStatus()` marks `age > 15s` as `STALE` and blocks verification, clicking `Refresh GPS` did not pass the previous `position.timestamp` (`minTimestampMs`) to `acquireBestGpsReading()`.
   - On Windows desktops, Chromium's `Geolocator` queries the OS Windows Location Service, which frequently returns a **cached Wi-Fi BSSID fix** with the exact same `position.timestamp` even when `maximumAge: 0` is requested. Without `minTimestampMs`, `acquireBestGpsReading()` accepted that same cached OS fix again.
3. **Why `Distance: 0.0 m` matched campus center (`18.740579, 73.872428`):**  
   The active session in PostgreSQL was originally created from the same Windows laptop on the same Wi-Fi network (`Use My GPS`), so the stored session `centerLatitude` / `centerLongitude` is literally `18.740579, 73.872428`.
4. **Why accuracy remained `241 m` on Desktop:**  
   Desktop/laptop browsers without hardware GNSS rely on `Wi-Fi / OS Network Positioning`, which has ~100–500 m uncertainty. `enableHighAccuracy: true` requests the best provider available on the device, but cannot create GPS hardware on a laptop. BioFence must not reduce `241 m` to `50 m` or bypass the `50 m` policy gate.

---

## 2. Changes Implemented

| File | Changes |
| :--- | :--- |
| [geolocation.js](file:///a:/SEM-VII/Project/Project/frontend/src/utils/geolocation.js) | • Added `minReadings = 3` (with `maxReadings = 4`) and prevented `idleTimer` from settling until `readingsCount >= minReadings`.<br>• Added `minTimestampMs` parameter to `normalizePosition()` and `acquireBestGpsReading()` so `Refresh GPS` rejects cached OS fixes whose `position.timestamp <= previousTimestamp`.<br>• Added detailed sample counters: `acceptedCount`, `staleCount`, `duplicateCount`, `implausibleCount`, `invalidCount`, `jumpCount`, and `totalRejectedCount`.<br>• Rejected duplicate `(lat, lng, timestamp)` or non-advancing timestamps within the same window. |
| [GeoLocationTracker.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/components/GeoLocationTracker.jsx) | • Tracked `lastTimestampRef` and passed `minTimestampMs` on manual `Refresh GPS` clicks.<br>• Guarded against overlapping in-flight requests.<br>• Cleared `coords`, `accuracy`, `readingStats`, and parent `userCoords` immediately on `Refresh GPS`.<br>• Displayed `accepted / rejected` sample counts and an explicit desktop/Wi-Fi positioning limitation notice when `accuracy > 50 m`. |
| [app.test.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/tests/app.test.jsx) | • Updated multi-sample `watchPosition` test to emit 3 distinct fresh samples.<br>• Added tests for `5 m`, `25 m`, `50 m` (pass) vs `100 m`, `241 m` (rejected), future timestamps (`+30 s`), duplicate sample filtering, and `Refresh GPS` `minTimestampMs` cached-fix rejection. |

---

## 3. Automated Test Execution Results

- **Frontend (`cd frontend; npm test -- --run`)**: **14/14 tests passed** in [app.test.jsx](file:///a:/SEM-VII/Project/Project/frontend/src/tests/app.test.jsx).
- **Frontend Build (`cd frontend; npm run build`)**: **Succeeded** (`vite build`).
- **Backend (`cd backend; mvn test`)**: Executed alongside frontend changes (pending final status check).

---

## 4. Hardware & Browser Limitations (Honest Assessment)

- **Laptop / Desktop Wi-Fi Positioning:** On a Windows/macOS laptop without a hardware GNSS receiver, `Wi-Fi / OS Network Positioning` typically reports `±100 m` to `±500 m` accuracy and may cache the OS location for several minutes. Under BioFence's `50 m` maximum accuracy and `15 s` maximum age policy, such desktop readings are intentionally rejected with a clear message rather than falsified or bypassed.
- **Real-Device Mobile GNSS Testing:** Live campus field testing on a smartphone with hardware GPS was not executed in this automated session and must be performed on-device.

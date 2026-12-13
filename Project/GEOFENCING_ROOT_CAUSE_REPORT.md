# BioFence Geofencing & GPS Root Cause Report

**Date:** 2026-12-10  
**Project:** Staff Biometric and Geofencing Based Attendance System (BioFence)

---

## 1. Executive Summary

Investigation of the BioFence GPS acquisition and geofencing verification pipeline identified seven interacting root causes that produced stale coordinates, `±500000.0m` accuracy displays, bypassed server-side accuracy checks, and boundary false positives.

---

## 2. Root Causes Identified

### RC-1: `±500000.0m` Accuracy Bug (Windows GeoIP Fallback + Missing Plausibility Gate)
- **Observed Symptom:** The UI displayed `±500000.0m` and allowed verification to proceed.
- **Root Cause:** Desktop browsers on Windows without a hardware GNSS or Wi-Fi positioning lock fall back to OS IP-based geolocation (`PositionSource.IPAddress`), which reports `position.coords.accuracy = 500000` (500 km in metres). Because `normalizePosition()` in `frontend/src/utils/geolocation.js` only checked `accuracy <= 0` with no upper physical plausibility bound, and `GeoLocationTracker.jsx` treated accuracy as non-blocking diagnostic metadata, `±500000.0m` was accepted and rendered directly.

### RC-2: Backend Ignored `accuracyMeters` / `accuracyM`
- **Root Cause:** Both `GeofenceService.validateLocationWithinSession()` and `AttendanceProcessingService.markAttendance()` hardcoded `accuracyCheckPassed = true` and never validated `accuracyM`/`accuracyMeters` against `null`, `NaN`, `Infinity`, `<= 0`, physical plausibility (`50,000m`), or the configured policy limit (`50m`). Additionally, `V9__increase_max_gps_accuracy_500m.sql` and `SecureAttendanceProperties` had raised the default limit to `500.0m`.

### RC-3: Silent Timestamp Fabrication & Excessive Staleness Window
- **Root Cause:** `normalizePosition()` in `frontend/src/utils/geolocation.js` contained `const timestamp = Number.isFinite(rawTs) && rawTs > 0 ? rawTs : nowMs;`, silently fabricating `Date.now()` when the browser returned an invalid/zero timestamp. Furthermore, `DEFAULT_MAX_GPS_AGE_MS` was `120000` (120s) on the frontend and `maxTimestampSkewSeconds` was `120` on the backend, accepting 2-minute-old cached readings and lacking a strict future-timestamp check on the client.

### RC-4: Point-in-Circle Check (`D <= R`) Ignored Horizontal Uncertainty (`A`)
- **Root Cause:** Both frontend and backend evaluated `distanceMeters <= permittedRadiusMeters` without incorporating `accuracyMeters`. A reading at `D = 240m` with `A = 40m` (true position potentially up to `280m` from campus) was approved instead of being flagged `UNCERTAIN`.

### RC-5: Stale React State During `Refresh GPS`
- **Root Cause:** In `GeoLocationTracker.jsx`, clicking `Refresh GPS` set `loading = true` without clearing parent `userCoords` via `onLocationChange(null, null)`. While re-acquiring GPS, `AttendanceMarkingPage` and `LiveLivenessScanner` continued to hold and could submit the previous coordinates.

### RC-6: Duplicated Frontend Geofence Logic & Falsy `0.0` Bug
- **Root Cause:** `AttendanceMarkingPage.jsx` implemented its own `calculateHaversineDistance()` (which checked `if (!lat1 || !lon1 ...)`—incorrectly treating `0.0°` equator/prime-meridian coordinates as missing) and its own `isInsideZone`/`isLocationVerified` logic instead of sharing a single evaluator with `GeoLocationTracker.jsx` and `LiveLivenessScanner.jsx`.

### RC-7: Legacy `/api/v1/attendance/mark` Lacked `@PreAuthorize` and Accuracy Validation
- **Root Cause:** `AttendanceController.markAttendance()` lacked an explicit `@PreAuthorize` annotation, and `AttendanceProcessingService.markAttendance()` bypassed GPS accuracy and 3-state boundary validation.

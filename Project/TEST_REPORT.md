# TEST_REPORT.md — Observed Test Execution Results

**Date:** 2026-12-10  
All test suites below were executed after code edits against the live workspace.

---

## 1. Python ML & FastAPI Tests (`face-service/`)

- **Command:** `.\.venv\Scripts\python.exe -m pytest -v`
- **Result:** **45 passed, 0 failed** in **9.83s** (2 deprecation warnings from Starlette `TestClient` / scikit-learn `SVC(probability=True)`).
- **Suites Covered:**
  - `tests/test_facenet_pipeline.py` (10 tests): Preprocessing tensor shape, 512-dim L2 normalization, batch extraction, SVM training/centroid rejection, FastAPI `/health`, `401` auth enforcement, invalid/blank images, strict 1:1 `VERIFIED` / `NOT_VERIFIED` (no identity leak) / `NOT_ENROLLED`.
  - `tests/test_pipeline.py` (16 tests): Corrupted/missing image handling, cropped boundary clamping, determinism, unknown low-confidence/low-similarity rejection, instant switch without stickiness, direct feature archive checks.
  - `tests/test_service_api.py` (19 tests): Health, auth rejection (no key / wrong key / fail-closed unset key), blank/oversize/multiple-face rejection, real face 512-dim embedding, pose sign conventions, blink `open -> closed -> open` transition check, planarity 3D vs rigid spoof, static repeated-image rejection, `/v1/verification/init`, low-light & blurry frame rejection, screen-replay moiré & bezel spoof detection, unenrolled `/v1/analyze-sequence`.

---

## 2. Java Spring Boot Backend Tests (`backend/`)

- **Command:** `cmd /c mvn test`
- **Result:** **31 tests run, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS` in 16.596s under Java `25.0.3` with `H2` test profile + Mockito/ByteBuddy `1.17.5`).
- **Suites Covered:**
  - `AuthIntegrationTest`: **6 passed** (login, `/me`, forbidden endpoints, OTP reset flow & lockout).
  - `HaversineDistanceCalculatorTest`: **4 passed** (exact zero distance, campus perimeter check, boundary distances).
  - `LeaveSalaryWorkflowTests`: **2 passed** (leave/on-duty approval deductions, policy-driven monthly salary calculation).
  - `SecureAttendanceTests`: **5 passed** (feature gate, geofence violation & GPS timestamp skew rejection, spoof/liveness failure rejection, token replay rejection, duplicate check-in prevention).
  - `AttendanceProcessingServiceTest`: **7 passed** (active staff, enrollment checks, session validation, attendance persistence, manual corrections).
  - `AttendanceSessionServiceTest`: **2 passed** (session creation & closing).
  - `StaffServiceTest`: **5 passed** (staff CRUD, biometric enrollment, embedding storage).

---

## 3. React Frontend Automated Tests & Production Build (`frontend/`)

- **Test Command:** `npm test` (`vitest run`, `jsdom` + `@testing-library/react`)
- **Result:** **5 passed, 0 failed** in **3.98s** (`Test Files 1 passed`).
  - `ThemeProvider` defaults to clean light theme.
  - `Pagination` 0-indexed props and next-page callback.
  - `GeoLocationTracker` displays GPS permission denial without any GPS simulation bypass button.
  - `LiveLivenessScanner` reports camera `NotAllowedError` permission denial cleanly and prevents duplicate runs.
  - `AttendanceMarkingPage` displays `NOT_ENROLLED` warning banner and switches between `CHECK_IN` and `CHECK_OUT` cleanly.
- **Build Command:** `npm run build` (`vite build`)
- **Result:** **Succeeded** (`1972 modules transformed`, built in `12.04s`).

---

## 4. Live Full-Stack Integration Tests (`React :5173 -> Spring Boot :8080 -> FastAPI :8000/:8001 -> PostgreSQL 18 :5432`)

Executed via `run_benchmark.ps1` + `integration_benchmark.py` with temporary benchmark rows cleaned up afterwards:
- Unauthenticated calls to `:8000/api/v1/verify` and `:8001/v1/embed`: **`401`** rejected (`PASS`).
- Strict 1:1 `EMP004` (`Sujay`) genuine match (`:8000`): **`200` `VERIFIED`**, confidence `0.8077`, similarity `0.8541` (`PASS`).
- Strict 1:1 impostor (`Sujay` claiming `EMP001`): **`200` `NOT_VERIFIED`**, similarity `0.3742`, `verified_staff_name=null` (`PASS`).
- Strict 1:1 unenrolled `EMP999`: **`200` `NOT_ENROLLED`** (`PASS`).
- Blurry probe rejection (`:8000`): `match=False`, `TOO_BLURRY: Image quality is insufficient for verification.` (`PASS`).
- Sequence static/frontal spoof rejection (`:8001`): `temporal` passed at `1700ms`, `actions` rejected `ACTION_NOT_PERFORMED` (`PASS`).
- Vite proxy login (`admin` & `sujay`) + all 7 V7 APIs (`/departments`, `/designations`, `/policies`, `/leaves/types`, `/holidays`, `/salary/structures`, `/performance/timings`): **all `200 OK`** (`PASS`).
- Geofence checks (`poor_acc=300m -> 400`, `far_gps -> 400`, valid `12m -> 200` + challenge `200`): **all verified** (`PASS`).

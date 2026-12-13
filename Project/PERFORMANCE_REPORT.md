# PERFORMANCE_REPORT.md — Measured Latencies & Optimizations

**Date:** 2026-12-10  
**Target SLA:** Staff verification <= **5,000 ms** end-to-end without bypassing security.

---

## 1. Optimizations Implemented

1. **Single-Load In-Memory Models & Threadpool Offloading (`api.py`, `service_api.py`, `utils.py`)**:
   - FaceNet `InceptionResnetV1` (`vggface2`), MediaPipe detector, MediaPipe `FaceLandmarker`, and SVM/scaler artifacts are loaded once at startup and shared between `api.py` and `service_api.py` (eliminating duplicate ~7s FaceNet cold initialization).
   - Inference executes in `torch.inference_mode()` on `FACENET_DEVICE=auto` (CUDA if available, CPU fallback) and offloads CPU work cleanly via `starlette.concurrency.run_in_threadpool` with locks instead of blocking the async event loop.
   - `MobileNetV3` fallback is loaded lazily only when requested.
2. **Pre-Check Enrollment & 1:1 Comparison**:
   - `POST /v1/verification/init` checks enrollment status in **3.5–5.4 ms** before running camera capture or heavy tensor inference.
   - Verification compares only against the target employee (`NOT_ENROLLED` returns in **0.01 ms** without embedding extraction).
3. **Compact Frame Capture & Batched Sequence Inference (`LiveLivenessScanner.jsx`, `liveness.py`)**:
   - Reduced sequence capture to **6–8 frames** (`framesPerAction <= 3`) instead of excessive frame bursts and batched FaceNet extraction across 3 frames in one pass (`extract_batch`).
4. **Indexed PostgreSQL Queries (`V7`)**:
   - Added indexes across `verification_attempts`, `audit_logs`, `face_templates`, `attendance_corrections`, `leave_requests`, `on_duty_requests`, `salary_deductions`, and `verification_timings`.

---

## 2. Actual Measured Verification & API Latencies

*(CPU execution measured on Windows host with live PostgreSQL 18, Spring Boot `:8080`, Vite `:5173`, FastAPI `:8000`/`:8001`)*

| Stage / Operation | Measured Latency (ms) | Notes |
|---|---|---|
| Verification Init (`POST /v1/verification/init`) | **3.5 – 5.4 ms** | Pre-check before camera capture |
| Geofence Validation (`POST /api/sessions/{id}/verify-location` via `:5173`) | **36.2 ms** | Haversine + accuracy + token generation |
| Liveness Challenge (`POST /api/sessions/{id}/liveness-challenge` via `:5173`) | **44.1 ms** | CSPRNG challenge + nonce issuance |
| Direct 1:1 Face Detection (`:8000`) | **2.03 – 7.05 ms** | MediaPipe BlazeFace |
| Direct 1:1 FaceNet Embedding (`:8000`, CPU) | **66.87 – 101.74 ms** | `InceptionResnetV1` 512-dim |
| Direct 1:1 Cosine + SVM Matching (`:8000`) | **1.74 – 15.71 ms** | Single-employee comparison |
| Direct 1:1 Verify Total HTTP Round-Trip (5 sequential runs) | **79.3 – 146.3 ms** (avg **104.8 ms**) | Warm steady-state ~83–108 ms |
| 3 Concurrent 1:1 Requests Wall-Clock (`ThreadPoolExecutor(3)`) | **142.3 ms** | All 3 returned HTTP `200` |
| Unenrolled Short-Circuit (`EMP999`) | **0.01 – 0.02 ms** | Immediate `NOT_ENROLLED` |
| Sequence Anti-Spoof / Liveness Rejection (`:8001`, 6 frames HTTP) | **79.0 ms** (`73.0 ms` internal) | Fast fail on `ACTION_NOT_PERFORMED` |
| V7 Domain Endpoints via Vite Proxy (`:5173 -> :8080 -> PostgreSQL`) | **20.9 – 59.3 ms** | Departments, policies, leaves, holidays, payroll |

**End-to-End Budget Analysis:**
Even assuming a realistic **1.6–2.2s** human live camera capture window for 2 randomized actions (`6–8 frames`), adding server geofence (`36ms`), challenge (`44ms`), 6-frame liveness + batched FaceNet + DB commit yields an end-to-end verification budget well below **3.0 seconds** — comfortably within the **<= 5.0 second** institutional target. *Note: Full un-mocked human-webcam `CHECK_IN -> CHECK_OUT` interactive browser latency was not benchmarked with a physical camera feed in this headless environment; stage estimates above combine measured live HTTP/ML CPU timings with frontend capture duration.*

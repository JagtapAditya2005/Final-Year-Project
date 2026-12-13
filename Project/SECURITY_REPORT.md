# SECURITY_REPORT.md — Hardening & Verification Summary

**Date:** 2026-12-10

---

## 1. Security Vulnerabilities Remediated

1. **Removed Hardcoded Secrets & Weak Fallbacks (`application.yml`, `JwtTokenProvider.java`)**:
   - Removed default hardcoded DB passwords and fallback JWT secrets.
   - `JwtTokenProvider` now fails fast at startup if `JWT_SECRET` is blank or shorter than 32 bytes instead of zero-padding weak keys.
   - Disabled verbose Tomcat/Spring error payloads in production (`server.error.include-message: never`, `include-binding-errors: never`) and made Swagger UI configurable via `SWAGGER_ENABLED` (default `false`).
2. **Stopped Overwriting User Passwords on Startup (`DataInitializer.java`)**:
   - Added `app.seed.enabled` (default `true`) and `app.seed.reset-passwords` (default `false`), preventing every Spring Boot startup from resetting changed account passwords back to defaults.
3. **Locked Down Internal FastAPI Services (`face-service/src/api.py`, `src/service_api.py`)**:
   - Enforced fail-closed `X-Internal-Api-Key` / Bearer header validation across all verification, embedding, enrollment, and deletion endpoints (verified `401 Unauthorized` when missing/invalid).
   - Replaced wildcard CORS with configurable `CORS_ALLOWED_ORIGINS` (`http://localhost:8080`, `http://127.0.0.1:8080`).
   - Removed raw `dataset/` baking from `face-service/Dockerfile` and switched enrollment default `save_raw_photos=False`.
4. **Prevented Employee Identity Leakage (`api.py`, `service_api.py`, `FaceVerificationService.java`)**:
   - Verification checks strictly `1:1` against `expected_staff_id` only and returns `VERIFIED`, `NOT_VERIFIED`, `NOT_ENROLLED`, or `LOW_CONFIDENCE`. On mismatch, `verified_staff_id` and `verified_staff_name` are always `null`.
5. **Removed Client-Side GPS Simulation Bypass (`GeoLocationTracker.jsx`)**:
   - Removed `"Simulate Campus GPS"` and `"Simulate Location at Session Coordinates"` buttons; geofencing is validated server-side (`HaversineDistanceCalculator`, max GPS accuracy `100m`, timestamp skew check, single-use `locationToken`).
6. **Password Recovery & CSV Export Hardening (`AuthService.java`, `EmailService.java`, `ReportService.java`)**:
   - Masked email returned in forgot-password responses; added 5-attempt OTP lockout (`attempt_count` on `password_reset_otps`); redacted SMTP stack details from errors.
   - Added CSV formula-injection escaping (`=`, `+`, `-`, `@` prefix neutralization) and `StaffController` sort field allowlisting.
7. **Biometric Consent & Deletion (`V7`, `StaffController`, `StaffManagementPage`, `ProfilePage`)**:
   - Added `consent_given`, `consent_timestamp`, `consent_version`, `retention_until`, and `deleted_at` tracking, plus `DELETE /api/v1/staff/{staffId}/biometric`.
8. **Pending Action Required by Repository Owner**:
   - Any credentials previously placed in local `.env` / `backend/.env` files prior to rotation (e.g., `SPRING_MAIL_PASSWORD`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`, `FACE_SERVICE_API_KEY`) should be rotated before staging/production deployment using `.env.example` templates.

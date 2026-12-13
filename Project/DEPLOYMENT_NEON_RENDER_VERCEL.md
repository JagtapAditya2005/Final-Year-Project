# BioFence Production Deployment Guide (Neon DB + Render + Vercel)

**Architecture:** `React (Vercel)` → `Spring Boot (Render)` → `FastAPI ML (Render)` + `Neon PostgreSQL`

React never communicates directly with the Python ML service; all browser requests go through the Spring Boot backend.

---

## 1. Summary of Deployment Changes Prepared in Codebase

### Backend (`backend/`)
- **[backend/Dockerfile](backend/Dockerfile)**: Added a 2-stage Java 21 Maven + Temurin JRE Alpine Docker build (`-XX:MaxRAMPercentage=75.0`) bound to Render's dynamic `${PORT:-8080}`.
- **[backend/.dockerignore](backend/.dockerignore)**: Excluded `target/`, `.idea/`, and `.env` from Docker build contexts.
- **[AttendanceApplication.java](backend/src/main/java/com/attendance/AttendanceApplication.java)**: Added `normalizeDatasourceUrl()` so standard Neon/Render URIs (`postgresql://user:pass@host/db?sslmode=require`) automatically convert into `jdbc:postgresql://host:5432/db?sslmode=require` with credentials extracted if `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` are unset.
- **[HealthController.java](backend/src/main/java/com/attendance/controller/HealthController.java)**: Added public `GET /health`, `GET /api/v1/health`, and `GET /actuator/health` returning live database (`SELECT 1`) status for Render health checks.
- **[SecurityConfig.java](backend/src/main/java/com/attendance/config/SecurityConfig.java)**: Updated CORS to use `setAllowedOriginPatterns` (supporting exact Vercel URLs and preview patterns such as `https://*.vercel.app`) and permitted `/`, `/health`, `/api/v1/health`, `/actuator/health`.
- **[application.yml](backend/src/main/resources/application.yml)**: Made HikariCP pool sizes and timeouts configurable (`HIKARI_CONNECTION_TIMEOUT_MS=30000`, `HIKARI_MAX_LIFETIME_MS=300000`, `HIKARI_MIN_IDLE=1`) for Neon serverless compute wakeups.

### Face ML Service (`face-service/`)
- **[face-service/src/api.py](face-service/src/api.py) & [face-service/src/service_api.py](face-service/src/service_api.py)**: Unified `/api/v1/*` (`biometric_router`) and `/v1/*` inside `src.service_api:app` with Bearer + `X-Internal-Api-Key` fallback and `GET /` + `GET /health`. This lets a **single** Render `face-service` container serve both enrollment/prediction and passive anti-spoofing/embeddings without doubling RAM.
- **[face-service/Dockerfile](face-service/Dockerfile)**: Pre-caches `InceptionResnetV1(pretrained='vggface2')` weights at build time into `/app/.cache/torch` (`TORCH_HOME`), binds `${PORT:-8001}`, and sets `HEALTHCHECK --start-period=60s`.
- **[face-service/.gitignore](face-service/.gitignore) & [face-service/.dockerignore](face-service/.dockerignore)**: Un-ignored `staff_facenet_svm.joblib`, `facenet_scaler.joblib`, and `facenet_label_encoder.joblib` so trained model artifacts are committed to Git, while keeping raw images (`dataset/employees/*/*`, `dataset/original/*/*`) excluded.
- **[render.yaml](render.yaml)**: Added Render Blueprint defining `biofence-face-service` and `biofence-backend`.

### Frontend (`frontend/`)
- **[frontend/src/services/api.js](frontend/src/services/api.js)**: Fixed mobile-OTP forgot-password and first-login endpoints (`ROOT_API_BASE_URL` derived from `VITE_API_BASE_URL`) so requests target your Render backend instead of `/api` on Vercel.
- **[frontend/vercel.json](frontend/vercel.json)**: Added Vite SPA fallback rewrite (`/(.*) -> /index.html`) and `Permissions-Policy: camera=(self), geolocation=(self)` headers.

---

## 2. Step-by-Step Deployment Flow

### Step 1: Push Your Code to GitHub
Make sure local `.env` files remain ignored (only `.env.example` and code/model files are committed):
```powershell
git init
git add .
git status   # Confirm NO .env files appear in staged changes!
git commit -m "Prepare BioFence for Neon DB, Render, and Vercel deployment"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

---

### Step 2: Create PostgreSQL Database on Neon DB
1. Sign in at **https://console.neon.tech** and click **New Project**.
2. Choose:
   - **Postgres Version:** `16` (recommended for Flyway 10 compatibility).
   - **Region:** Closest to your Render region (e.g., `US East (Ohio)` or `Singapore`).
3. Click **Connect** → copy the **Connection string** (direct or pooled):
   ```text
   postgresql://<neon_user>:<neon_password>@<ep-host>.aws.neon.tech/neondb?sslmode=require
   ```
   *(Spring Boot Flyway will automatically create all 14 schema migrations `V1__initial_schema.sql` through `V14__mobile_otp_authentication.sql` and seed defaults on the first backend boot.)*

> **Note:** On Neon Free Tier, idle compute scales to zero after ~5 minutes. The first login request after idle wake may take ~1–3 seconds while Neon wakes up.

---

### Step 3: Deploy `face-service` on Render (Deploy This First!)
1. Go to **https://dashboard.render.com** → **New +** → **Web Service**.
2. Connect your GitHub repository and configure:
   - **Name:** `biofence-face-service`
   - **Region:** Same region as Neon DB & Backend
   - **Root Directory:** `face-service`
   - **Language / Runtime:** `Docker`
   - **Instance Type:** Recommended **Standard (2 GB RAM)** — PyTorch CPU + FaceNet + MediaPipe BlazeFace + FaceLandmarker + MiniFASNet typically exceed 512 MB Free/Starter RAM.
   - **Health Check Path:** `/health`
3. Add **Environment Variables**:
   - `FACE_SERVICE_HOST` = `0.0.0.0`
   - `FACENET_DEVICE` = `cpu`
   - `ANTISPOOF_DEVICE` = `cpu`
   - `FACE_SERVICE_API_KEY` = `<generate a strong random 32+ char secret>` *(save this exact value for Backend!)*
   - `FACENET_CONFIDENCE_THRESHOLD` = `0.60`
   - `FACENET_SIMILARITY_THRESHOLD` = `0.65`
4. Click **Deploy Web Service**. Wait until `GET /health` returns `"status": "UP"` and copy your service URL, e.g.:
   `https://biofence-face-service.onrender.com`

---

### Step 4: Deploy `backend` (Spring Boot) on Render
1. On **Render Dashboard** → **New +** → **Web Service**.
2. Select the same GitHub repository and configure:
   - **Name:** `biofence-backend`
   - **Region:** Same region as `biofence-face-service` and Neon DB
   - **Root Directory:** `backend`
   - **Language / Runtime:** `Docker`
   - **Instance Type:** Starter (512 MB works with `-XX:MaxRAMPercentage=75.0`) or Standard
   - **Health Check Path:** `/api/v1/health`
3. Add **Environment Variables**:
   - **Database (Neon):**
     - `SPRING_DATASOURCE_URL` = `postgresql://<neon_user>:<neon_password>@<ep-host>.aws.neon.tech/neondb?sslmode=require` *(or JDBC `jdbc:postgresql://...`)*
     - `SPRING_DATASOURCE_USERNAME` = `<neon_user>`
     - `SPRING_DATASOURCE_PASSWORD` = `<neon_password>`
   - **Security & JWT:**
     - `JWT_SECRET` = `<generate >= 48 chars secret, e.g. from: openssl rand -base64 48>`
     - `JWT_EXPIRATION_MS` = `86400000`
     - `CORS_ALLOWED_ORIGINS` = `http://localhost:5173,https://your-app.vercel.app` *(update with exact Vercel URL after Step 5!)*
     - `SWAGGER_ENABLED` = `false`
   - **ML Face Service Connection (pointing BOTH URLs to your single `face-service` Render URL):**
     - `BIOMETRIC_PROVIDER` = `fastapi`
     - `BIOMETRIC_BASE_URL` = `https://biofence-face-service.onrender.com`
     - `FACE_SERVICE_URL` = `https://biofence-face-service.onrender.com`
     - `FACE_SERVICE_API_KEY` = `<EXACT same secret from Step 3>`
     - `BIOMETRIC_SERVICE_TOKEN` = `<EXACT same secret from Step 3>`
     - `SECURE_ATTENDANCE_ENABLED` = `true`
   - **Seed & Email / OTP (Optional):**
     - `SEED_ENABLED` = `true` *(set to `false` after initial admin/seed setup or change default passwords immediately!)*
     - `SMS_PROVIDER` = `MOCK` *(or `MSG91` / `TWILIO` with credentials)*
     - `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` *(if using email OTP)*
4. Click **Deploy Web Service**. Verify `https://biofence-backend.onrender.com/api/v1/health` returns:
   `{"status":"UP","service":"attendance-system-backend",...,"database":"UP"}`

---

### Step 5: Deploy `frontend` (React + Vite) on Vercel
1. Go to **https://vercel.com/new** and import your GitHub repository.
2. Configure **Project Settings**:
   - **Framework Preset:** `Vite`
   - **Root Directory:** `frontend` *(Important!)*
   - **Build Command:** `npm run build`
   - **Output Directory:** `dist`
3. Add **Environment Variables**:
   - `VITE_API_BASE_URL` = `https://biofence-backend.onrender.com/api/v1` *(no trailing slash)*
   - `VITE_APP_NAME` = `BioFence Attendance`
4. Click **Deploy** and copy your production URL, e.g.:
   `https://biofence.vercel.app`

---

### Step 6: Final Cross-Origin Wiring & Verification
1. Go back to **Render Dashboard** → `biofence-backend` → **Environment** → update:
   ```text
   CORS_ALLOWED_ORIGINS=https://biofence.vercel.app,https://biofence-*.vercel.app
   ```
   *(Save & redeploy backend — `SecurityConfig` supports origin patterns like `https://*.vercel.app` cleanly).*
2. Open `https://biofence.vercel.app` over **HTTPS** (required by mobile & desktop browsers for `navigator.mediaDevices.getUserMedia` camera access and `navigator.geolocation` GPS access).
3. Test end-to-end:
   - Log in with seeded admin or change seeded passwords immediately.
   - Open **Staff Management** → confirm biometric enrollment stores embeddings in Neon DB (`face_templates` / `biometric_enrollments`).
   - Create an attendance session with GPS coordinates and mark attendance via webcam + geolocation.

> **Important Note on Render Ephemeral Disk:**
> FaceNet 512-dim embeddings stored in Neon PostgreSQL (`biometric_enrollments` and `face_templates`) persist across Render restarts/redeploys. However, local files saved inside `face-service/dataset/` or newly retrained `.joblib` SVM files inside a Render container are ephemeral unless backed by a Render Persistent Disk mounted on `/app/dataset` and `/app/models` (or relying on Neon DB `face_templates` 1:1 embeddings, which already persist in Neon).

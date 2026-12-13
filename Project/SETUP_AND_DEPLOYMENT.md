# SETUP_AND_DEPLOYMENT.md — Environment, Run & Test Commands

**Date:** 2026-12-10

---

## 1. Prerequisites
- **PostgreSQL 18** running on `127.0.0.1:5432` with database `attendance_db`
- **Java JDK 21–25** + **Apache Maven 3.9+** (`JAVA_HOME` configured)
- **Python 3.12** with virtual environment `face-service\.venv` (`pip install -r face-service\requirements.txt`)
- **Node.js 18+ / npm** (`frontend\node_modules` installed)

---

## 2. Environment Configuration
Use the updated templates before running:
- `backend/.env` (from `backend/.env.example`): Configure `SPRING_DATASOURCE_*`, strong 32+ byte `JWT_SECRET`, `BIOMETRIC_SERVICE_TOKEN` == `FACE_SERVICE_API_KEY`, `SEED_ENABLED=true`, `SEED_RESET_PASSWORDS=false`, `SWAGGER_ENABLED=false`.
- `face-service/.env` (from `face-service/.env.example`): Configure matching `FACE_SERVICE_API_KEY`, `CORS_ALLOWED_ORIGINS=http://localhost:8080,http://127.0.0.1:8080`, `FACENET_DEVICE=auto`, calibrated `FACENET_CONFIDENCE_THRESHOLD=0.60`, `FACENET_SIMILARITY_THRESHOLD=0.65`.
- `frontend/.env` (from `frontend/.env.example`): `VITE_API_BASE_URL=/api/v1`, `VITE_PORT=5173`.

---

## 3. Running Services

### Unified Command (All 4 Environments Concurrently)
```powershell
.\run-all.cmd
# or:
powershell -ExecutionPolicy Bypass -File .\run-all.ps1
```
Starts:
1. Face Model API (`:8000`)
2. Liveness & Embedding Service (`:8001`)
3. Spring Boot Backend (`:8080`, auto-applies Flyway V1–V7)
4. React Vite Dev Server (`:5173`)

### Individual Service Commands
- **Python FastAPI (`face-service/`)**:
  ```powershell
  cd face-service
  .\.venv\Scripts\python.exe -m src.api
  .\.venv\Scripts\python.exe -m src.service_api
  ```
- **Spring Boot (`backend/`)**:
  ```powershell
  cd backend
  mvn clean compile
  mvn spring-boot:run
  ```
- **React Frontend (`frontend/`)**:
  ```powershell
  cd frontend
  npm install
  npm run dev
  # Production build:
  npm run build
  ```

---

## 4. Database Migrations & Backup Summary
- **Flyway V7 Migration**: `backend/src/main/resources/db/migration/V7__enterprise_attendance_leave_salary.sql` (applied cleanly alongside V1–V6 on `attendance_db`).
- **Pre-Migration Backup**: Taken via `pg_dump` to `attendance_db_backup.sql` in scratch workspace prior to V7 rollout.

---

## 5. Verification & Automated Test Commands
- **ML & FastAPI Tests (`45` tests)**:
  ```powershell
  cd face-service
  .\.venv\Scripts\python.exe -m pytest -v
  ```
- **Spring Boot Tests (`31` tests)**:
  ```powershell
  cd backend
  mvn test
  ```
- **Frontend Unit/UI Tests (`5` tests) & Build**:
  ```powershell
  cd frontend
  npm test
  npm run build
  ```
- **ML Model Retraining (when dataset changes)**:
  ```powershell
  cd face-service
  .\.venv\Scripts\python.exe -m src.retrain_model
  ```

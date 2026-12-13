# BioFence — Staff Biometric & Geofencing Based Attendance System

A production-grade, enterprise-ready full-stack attendance system for educational and institutional staff, featuring **Real-Time AI Face Recognition (FaceNet VGGFace2 + MediaPipe BlazeFace)** and **High-Precision Geofencing (Haversine Formula Engine)**.

---

## 1. System Architecture

```text
 ┌────────────────────────────────────────────────────────┐
 │           React.js (Vite) Single Page App              │
 │  - Webcam Face Capture with Reticle & Liveness HUD     │
 │  - Real-Time HTML5 High-Accuracy GPS Radar             │
 │  - Role-Aware Dynamic UI (Admin, Teacher, Staff)       │
 └─────────────────────────▲──────────────────────────────┘
                           │ REST (JSON, JWT Bearer)
                           ▼
 ┌────────────────────────────────────────────────────────┐
 │      Spring Boot 3.3.4 (Java 21 LTS) Backend           │
 │  - Spring Security with Stateless JWT Authentication   │
 │  - Role-Based Access Control (RBAC)                    │
 │  - Backend Haversine Geofence Distance Validation      │
 │  - Idempotency & DB Unique Constraint Protection       │
 │  - Flyway Versioned Database Migrations                │
 │  - OpenAPI 3.0 / Swagger UI Documentation              │
 └───────────▲────────────────────────────────▲───────────┘
             │                                │
             │ HTTP (RestClient)              │ JDBC (HikariCP)
             ▼                                ▼
 ┌───────────────────────────┐   ┌───────────────────────────┐
 │ Python FastAPI Service    │   │ PostgreSQL Database       │
 │ - MediaPipe BlazeFace     │   │ - users & staff_profiles  │
 │ - FaceNet InceptionResnet │   │ - biometric_enrollments   │
 │ - Calibrated RBF SVM      │   │ - attendance_sessions     │
 │ - Cosine Centroid Gate    │   │ - attendance_records      │
 │ (face-service/)            │   │ - verification_attempts   │
 └───────────────────────────┘   │ - audit_logs              │
                                 └───────────────────────────┘
```

---

## 2. Directory Structure

```text
Project/
├── face-service/                     # Python Biometric & Liveness Microservice (FastAPI + FaceNet)
│   ├── dataset/                      # Enrolled staff face dataset (EMP001-EMP006)
│   ├── models/                       # Trained SVM weights, centroids & scalers
│   ├── src/                          # FastAPI servers (api.py on 8000, service_api.py on 8001) & FaceNet pipeline
│   └── tests/                        # Automated Python tests
├── backend/                          # Java 21 Spring Boot 3.3 Maven Application
│   ├── src/main/java/com/attendance/
│   │   ├── common/                   # Haversine calculator, ApiResponse, ErrorResponse, GlobalExceptionHandler
│   │   ├── config/                   # SecurityConfig, JwtTokenProvider, OpenApiConfig, DataInitializer
│   │   ├── controller/               # Auth, Staff, Session, Attendance, Dashboard, Report REST controllers
│   │   ├── dto/                      # Typed DTOs for Auth, Staff, Session, Attendance, Biometrics, Dashboard
│   │   ├── entity/                   # JPA Entities (User, StaffProfile, AttendanceSession, AttendanceRecord, etc.)
│   │   ├── exception/                # GeofenceException, BiometricVerificationException, etc.
│   │   ├── repository/               # Spring Data JPA Repositories
│   │   └── service/                  # Business services & FastApiBiometricClient / MockBiometricService
│   ├── src/main/resources/           # application.yml & Flyway migrations (V1, V2)
│   ├── src/test/java/com/attendance/ # Unit & Integration Test Suite (16 automated tests)
│   └── pom.xml                       # Maven Project Configuration
├── frontend/                         # React 18 + Vite Modern Web Application
│   ├── src/
│   │   ├── components/               # Navbar, CameraCapture, GeoLocationTracker, StatusBadge
│   │   ├── context/                  # AuthContext with role helpers
│   │   ├── pages/                    # Login, AttendanceMarking, SessionManager, Staff, Reports, Dashboard, Profile
│   │   ├── services/                 # Reusable API Client with JWT Bearer injection
│   │   ├── App.jsx                   # Main routing & protected layout
│   │   └── index.css                 # Custom design system with glassmorphism & rich dark mode
│   ├── package.json
│   └── vite.config.js
└── docker-compose.yml                # Local PostgreSQL service container
```

---

## 3. Pre-Seeded Evaluation Accounts

The system automatically initializes standard role accounts with BCrypt hashing upon startup for instant testing:

| Username | Password | Role | Associated Staff Code | Full Name |
| :--- | :--- | :--- | :--- | :--- |
| **admin** | `Admin@123` | `ROLE_ADMIN` | — | System Administrator |
| **teacher** | `Teacher@123` | `ROLE_TEACHER` | — | Faculty Teacher |
| **aditya** | `Staff@123` | `ROLE_STAFF` | `EMP001` | Aditya Patil |
| **sanket** | `Staff@123` | `ROLE_STAFF` | `EMP002` | Sanket Kadam |
| **dnyaneshwar** | `Staff@123` | `ROLE_STAFF` | `EMP003` | Dnyaneshwar Shinde |
| **sujay** | `Staff@123` | `ROLE_STAFF` | `EMP004` | Sujay Babar |
| **hod_mam** | `Staff@123` | `ROLE_STAFF` | `EMP005` | HOD Mam |
| **principal** | `Staff@123` | `ROLE_STAFF` | `EMP006` | Principal Sir |

> **Tip:** The frontend login screen includes one-click demo access buttons for instant role switching without manual typing!

---

## 4. Quick Start & Local Execution

### Step 1: Start PostgreSQL (or use Docker)
If you have PostgreSQL running locally on port `5432`:
Create the database:
```sql
CREATE DATABASE attendance_db;
```

Alternatively, launch PostgreSQL via Docker:
```bash
docker compose up -d postgres
```

### Step 2: Run Spring Boot Backend
Open a terminal in `backend/`:
```bash
cd backend
mvn spring-boot:run
```
- Server starts on: **`http://localhost:8080`**
- Swagger UI / OpenAPI docs: **`http://localhost:8080/swagger-ui.html`**
- Raw OpenAPI schema: **`http://localhost:8080/v3/api-docs`**

### Step 3: Run React Frontend
Open another terminal in `frontend/`:
```bash
cd frontend
npm install
npm run dev
```
- Open browser at: **`http://localhost:5173`**

### Step 4: Run Python FaceNet & Liveness Microservices
To run the live FaceNet AI biometric & liveness pipelines:
```bash
cd face-service
# Ensure Python virtual environment is activated
python -m src.api          # Biometric Recognition & Enrollment API on port 8000
python -m src.service_api  # Liveness & Embedding Service on port 8001
```

### Step 5: Run All Services Together (Single Command)
Run **Model API (8000)**, **Liveness Service (8001)**, **Spring Boot Backend (8080)**, and **React Frontend (5173)** simultaneously:
```powershell
.\run-all.ps1
```
To enable live FastAPI biometric calls in Spring Boot, set:
```properties
BIOMETRIC_PROVIDER=fastapi
BIOMETRIC_BASE_URL=http://127.0.0.1:8000
```
*(By default, `BIOMETRIC_PROVIDER=mock` provides an active, documented development emulation adapter for seamless local evaluation without needing Python GPU dependencies).*

---

## 5. API Endpoints Specification

### Authentication
- `POST /api/v1/auth/login` — Authenticate and receive signed JWT token
- `GET /api/v1/auth/me` — Retrieve current authenticated staff profile & roles

### Staff Management (Admin / Teacher)
- `POST /api/v1/staff` — Create new staff member and user login (Admin only)
- `GET /api/v1/staff` — Paginated staff directory with search & department filters
- `GET /api/v1/staff/{staffId}` — Single staff details
- `PUT /api/v1/staff/{staffId}` — Update profile fields (Admin only)
- `PATCH /api/v1/staff/{staffId}/status` — Activate/deactivate account (Admin only)
- `POST /api/v1/staff/{staffId}/biometric-enrollment` — Update enrollment status (Admin only)
- `GET /api/v1/staff/{staffId}/biometric-status` — Get enrollment status and sample count

### Attendance Sessions (Teacher / Admin)
- `POST /api/v1/attendance-sessions` — Create new geofenced session with center coordinates & radius
- `GET /api/v1/attendance-sessions` — List all sessions paginated
- `GET /api/v1/attendance-sessions/active` — List currently active open sessions (Available to Staff)
- `GET /api/v1/attendance-sessions/{sessionId}` — Get session details
- `PATCH /api/v1/attendance-sessions/{sessionId}/close` — Manually close an active session

### Attendance Processing & Security
- `POST /api/v1/attendance/mark` — Submit biometric capture and GPS coordinates:
  1. Principal resolution (authenticated staff identity)
  2. Active session & time window verification
  3. Haversine distance geofence validation on backend
  4. Biometric identity & liveness verification
  5. DB unique constraint `(session_id, staff_profile_id)` protection
  6. Persistence & attempt audit logging
- `GET /api/v1/attendance` — Filtered attendance records with pagination
- `GET /api/v1/attendance/{attendanceId}` — Single attendance record
- `PATCH /api/v1/attendance/{attendanceId}/correct` — Manual correction with audit trail (Teacher / Admin)

### Dashboard & Reporting
- `GET /api/v1/dashboard/summary` — Daily KPI summary, active sessions, and security attempts
- `GET /api/v1/reports/attendance` — Multi-criteria reporting query
- `GET /api/v1/reports/attendance/export?format=csv` — Download RFC-4180 compliant CSV report

---

## 6. Automated Test Suite

Run the full backend test suite with Maven:
```bash
cd backend
mvn test
```

### Test Coverage Highlights:
- **`AuthIntegrationTest`**: Tests valid login, JWT generation, invalid credentials rejection (401), session access, and Role-Based Access Control (RBAC) 403 Forbidden enforcement.
- **`HaversineDistanceCalculatorTest`**: Tests precision spherical distance calculation, boundary tolerances, inside vs outside geofence conditions, and coordinate range validation.
- **`AttendanceProcessingServiceTest`**: Tests successful attendance check-in, geofence rejection, biometric mismatch rejection, duplicate attendance rejection (`ConflictException`), and expired session rejection.
- **`StaffServiceTest`**: Tests staff CRUD, unique constraint handling, and account activation/deactivation.

To build the React frontend production bundle:
```bash
cd frontend
npm run build
```

---

## 7. Key Engineering Principles

1. **Zero Client Trust**: All security-critical validations (staff identity from JWT principal, Haversine distance computation, time window verification, biometric matching) execute strictly on the Spring Boot backend.
2. **Race-Condition Idempotency**: Database unique constraint `uk_session_staff` on `(session_id, staff_profile_id)` guarantees duplicate check-ins cannot occur even under concurrent requests.
3. **Dual-Gate Unknown Rejection**: FaceNet 512-dim embedding similarity is checked against both calibrated SVM probability ($\ge 60\%$) and enrolled class centroid cosine distance ($\ge 0.65$).
4. **Comprehensive Auditing**: Every attempt—whether successful, out-of-bounds, or biometric mismatch—is logged in `verification_attempts` and `audit_logs` for forensic review.

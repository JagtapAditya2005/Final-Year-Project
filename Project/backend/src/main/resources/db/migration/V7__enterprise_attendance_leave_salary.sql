-- Flyway Migration V7: Enterprise Attendance, Check-Out, Leave, On-Duty, Holidays, Salary, Biometric Templates & Performance Telemetry

-- 1. Normalized Departments & Designations
CREATE TABLE IF NOT EXISTS departments (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(30) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS designations (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(30) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Backfill departments from existing staff_profiles & attendance_sessions
INSERT INTO departments (code, name)
SELECT
    UPPER(LEFT(REGEXP_REPLACE(dept, '[^A-Za-z0-9]+', '_', 'g'), 28)),
    dept
FROM (
    SELECT DISTINCT BTRIM(department) AS dept FROM staff_profiles WHERE department IS NOT NULL AND BTRIM(department) <> ''
    UNION
    SELECT DISTINCT BTRIM(department) AS dept FROM attendance_sessions WHERE department IS NOT NULL AND BTRIM(department) <> ''
) d
ON CONFLICT (name) DO NOTHING;

-- Backfill designations from existing staff_profiles
INSERT INTO designations (code, name)
SELECT
    UPPER(LEFT(REGEXP_REPLACE(desig, '[^A-Za-z0-9]+', '_', 'g'), 28)),
    desig
FROM (
    SELECT DISTINCT BTRIM(designation) AS desig FROM staff_profiles WHERE designation IS NOT NULL AND BTRIM(designation) <> ''
) g
ON CONFLICT (name) DO NOTHING;

ALTER TABLE staff_profiles
    ADD COLUMN IF NOT EXISTS department_id BIGINT REFERENCES departments(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS designation_id BIGINT REFERENCES designations(id) ON DELETE SET NULL;

UPDATE staff_profiles sp
SET department_id = d.id
FROM departments d
WHERE sp.department_id IS NULL AND BTRIM(sp.department) = d.name;

UPDATE staff_profiles sp
SET designation_id = g.id
FROM designations g
WHERE sp.designation_id IS NULL AND BTRIM(sp.designation) = g.name;

CREATE INDEX IF NOT EXISTS idx_staff_dept_id ON staff_profiles(department_id);
CREATE INDEX IF NOT EXISTS idx_staff_desig_id ON staff_profiles(designation_id);

-- 2. Configurable Institutional Attendance & Salary Policies
CREATE TABLE IF NOT EXISTS attendance_policies (
    id BIGSERIAL PRIMARY KEY,
    policy_name VARCHAR(80) NOT NULL UNIQUE,
    shift_start_time TIME NOT NULL DEFAULT '09:30:00',
    shift_end_time TIME NOT NULL DEFAULT '17:30:00',
    grace_minutes INT NOT NULL DEFAULT 15,
    early_leave_grace_minutes INT NOT NULL DEFAULT 15,
    half_day_threshold_minutes INT NOT NULL DEFAULT 240,
    full_day_min_minutes INT NOT NULL DEFAULT 420,
    default_geofence_radius_meters DOUBLE PRECISION NOT NULL DEFAULT 200.0,
    max_gps_accuracy_meters DOUBLE PRECISION NOT NULL DEFAULT 100.0,
    liveness_min_score DOUBLE PRECISION NOT NULL DEFAULT 0.50,
    face_match_threshold DOUBLE PRECISION NOT NULL DEFAULT 0.65,
    working_days_per_month INT NOT NULL DEFAULT 26,
    late_grace_count_per_month INT NOT NULL DEFAULT 3,
    late_deduction_per_instance NUMERIC(12, 2) NOT NULL DEFAULT 100.00,
    half_day_deduction_factor NUMERIC(5, 2) NOT NULL DEFAULT 0.50,
    unpaid_absent_deduction_factor NUMERIC(5, 2) NOT NULL DEFAULT 1.00,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO attendance_policies (policy_name)
VALUES ('DEFAULT_CAMPUS_POLICY')
ON CONFLICT (policy_name) DO NOTHING;

-- 3. Biometric Consent, Retention & Multi-Template Storage (without raw images)
ALTER TABLE biometric_enrollments
    ADD COLUMN IF NOT EXISTS consent_given BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS consent_timestamp TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS consent_version VARCHAR(30),
    ADD COLUMN IF NOT EXISTS retention_until TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP WITH TIME ZONE;

UPDATE biometric_enrollments
SET consent_given = TRUE,
    consent_timestamp = COALESCE(enrolled_at, CURRENT_TIMESTAMP),
    consent_version = COALESCE(consent_version, 'v1-seed')
WHERE status = 'ENROLLED' AND consent_given = FALSE;

CREATE TABLE IF NOT EXISTS face_templates (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE CASCADE,
    template_label VARCHAR(50) NOT NULL DEFAULT 'PRIMARY',
    embedding_json TEXT NOT NULL,
    quality_score DOUBLE PRECISION,
    model_version VARCHAR(50) NOT NULL DEFAULT 'facenet-vggface2-v2',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_face_templates_staff ON face_templates(staff_profile_id, active);

-- 4. Attendance Check-Out, Working Hours, Late/Early Flags & Immutable Correction Workflow
ALTER TABLE attendance_records
    ADD COLUMN IF NOT EXISTS check_out_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS check_out_latitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS check_out_longitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS check_out_distance_meters DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS check_out_confidence_score DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS worked_minutes INT,
    ADD COLUMN IF NOT EXISTS is_late BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS late_minutes INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS is_early_leave BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS early_leave_minutes INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS is_half_day BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS verification_session_id VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_attendance_verif_sess ON attendance_records(verification_session_id);

CREATE TABLE IF NOT EXISTS attendance_corrections (
    id BIGSERIAL PRIMARY KEY,
    attendance_record_id BIGINT NOT NULL REFERENCES attendance_records(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE CASCADE,
    requested_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    previous_status VARCHAR(30) NOT NULL,
    requested_status VARCHAR(30) NOT NULL,
    requested_check_in_at TIMESTAMP WITH TIME ZONE,
    requested_check_out_at TIMESTAMP WITH TIME ZONE,
    reason TEXT NOT NULL,
    approval_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewed_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    review_remarks TEXT,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_att_corr_record ON attendance_corrections(attendance_record_id);
CREATE INDEX IF NOT EXISTS idx_att_corr_staff_status ON attendance_corrections(staff_profile_id, approval_status);

-- 5. Leave Types, Leave Balances, Leave Requests, On-Duty & Holidays
CREATE TABLE IF NOT EXISTS leave_types (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(20) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    annual_quota INT NOT NULL DEFAULT 0,
    paid BOOLEAN NOT NULL DEFAULT TRUE,
    allow_half_day BOOLEAN NOT NULL DEFAULT TRUE,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO leave_types (code, name, annual_quota, paid, allow_half_day, description)
VALUES
    ('CL', 'Casual Leave', 12, TRUE, TRUE, 'Paid annual casual leave'),
    ('SL', 'Sick Leave', 10, TRUE, TRUE, 'Paid medical / sick leave'),
    ('EL', 'Earned Leave', 15, TRUE, FALSE, 'Paid earned / privilege leave'),
    ('LWP', 'Leave Without Pay', 0, FALSE, TRUE, 'Unpaid leave subject to salary deduction')
ON CONFLICT (code) DO NOTHING;

CREATE TABLE IF NOT EXISTS leave_balances (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE CASCADE,
    leave_type_id BIGINT NOT NULL REFERENCES leave_types(id) ON DELETE CASCADE,
    leave_year INT NOT NULL,
    allocated_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    used_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    remaining_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_leave_balance_staff_type_year UNIQUE (staff_profile_id, leave_type_id, leave_year)
);

-- Seed current year leave balances for existing staff profiles
INSERT INTO leave_balances (staff_profile_id, leave_type_id, leave_year, allocated_days, used_days, remaining_days)
SELECT sp.id, lt.id, EXTRACT(YEAR FROM CURRENT_DATE)::INT, lt.annual_quota, 0, lt.annual_quota
FROM staff_profiles sp
CROSS JOIN leave_types lt
WHERE lt.active = TRUE
ON CONFLICT (staff_profile_id, leave_type_id, leave_year) DO NOTHING;

CREATE TABLE IF NOT EXISTS leave_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE CASCADE,
    leave_type_id BIGINT NOT NULL REFERENCES leave_types(id) ON DELETE RESTRICT,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    total_days NUMERIC(6, 2) NOT NULL,
    half_day BOOLEAN NOT NULL DEFAULT FALSE,
    half_day_session VARCHAR(20),
    reason TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewed_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    review_remarks TEXT,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_leave_req_staff_status ON leave_requests(staff_profile_id, status);
CREATE INDEX IF NOT EXISTS idx_leave_req_dates ON leave_requests(start_date, end_date);

CREATE TABLE IF NOT EXISTS on_duty_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE CASCADE,
    duty_date DATE NOT NULL,
    end_date DATE NOT NULL,
    purpose VARCHAR(200) NOT NULL,
    location_name VARCHAR(200),
    remarks TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewed_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    review_remarks TEXT,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_od_req_staff_status ON on_duty_requests(staff_profile_id, status);

CREATE TABLE IF NOT EXISTS holidays (
    id BIGSERIAL PRIMARY KEY,
    holiday_date DATE NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    holiday_type VARCHAR(30) NOT NULL DEFAULT 'INSTITUTIONAL',
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_holidays_date ON holidays(holiday_date);

-- 6. Salary Structures & Monthly Deduction Calculations
CREATE TABLE IF NOT EXISTS salary_structures (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL UNIQUE REFERENCES staff_profiles(id) ON DELETE CASCADE,
    monthly_basic_salary NUMERIC(12, 2) NOT NULL DEFAULT 50000.00,
    allowances NUMERIC(12, 2) NOT NULL DEFAULT 10000.00,
    effective_from DATE NOT NULL DEFAULT CURRENT_DATE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO salary_structures (staff_profile_id, monthly_basic_salary, allowances, effective_from)
SELECT id, 50000.00, 10000.00, CURRENT_DATE
FROM staff_profiles
ON CONFLICT (staff_profile_id) DO NOTHING;

CREATE TABLE IF NOT EXISTS salary_deductions (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE CASCADE,
    payroll_year INT NOT NULL,
    payroll_month INT NOT NULL,
    working_days INT NOT NULL,
    present_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    paid_leave_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    unpaid_leave_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    half_days INT NOT NULL DEFAULT 0,
    late_count INT NOT NULL DEFAULT 0,
    absent_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    gross_salary NUMERIC(12, 2) NOT NULL,
    late_deduction_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    half_day_deduction_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    absent_deduction_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    unpaid_leave_deduction_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    total_deduction NUMERIC(12, 2) NOT NULL DEFAULT 0,
    net_salary NUMERIC(12, 2) NOT NULL,
    policy_snapshot TEXT,
    calculated_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    calculated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_salary_staff_month UNIQUE (staff_profile_id, payroll_year, payroll_month)
);

CREATE INDEX IF NOT EXISTS idx_salary_ded_period ON salary_deductions(payroll_year, payroll_month);

-- 7. Stage-Level Performance Telemetry & Verification Sessions
CREATE TABLE IF NOT EXISTS verification_timings (
    id BIGSERIAL PRIMARY KEY,
    verification_session_id VARCHAR(64) NOT NULL,
    staff_profile_id BIGINT REFERENCES staff_profiles(id) ON DELETE SET NULL,
    session_id BIGINT REFERENCES attendance_sessions(id) ON DELETE SET NULL,
    request_type VARCHAR(20) NOT NULL,
    outcome VARCHAR(30) NOT NULL,
    camera_capture_ms INT,
    face_detection_ms INT,
    liveness_ms INT,
    embedding_ms INT,
    matching_ms INT,
    geofence_ms INT,
    db_save_ms INT,
    total_ms INT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_verif_timings_created ON verification_timings(created_at);
CREATE INDEX IF NOT EXISTS idx_verif_timings_staff ON verification_timings(staff_profile_id);

-- 8. Security & Index Hardening on Existing Tables
ALTER TABLE verification_attempts ALTER COLUMN failure_reason TYPE TEXT;

ALTER TABLE password_reset_otps
    ADD COLUMN IF NOT EXISTS attempt_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_attempt_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_attempts_session ON verification_attempts(session_id);
CREATE INDEX IF NOT EXISTS idx_attempts_staff ON verification_attempts(staff_profile_id);
CREATE INDEX IF NOT EXISTS idx_attempts_session_time ON verification_attempts(session_id, attempted_at);
CREATE INDEX IF NOT EXISTS idx_audit_user ON audit_logs(user_id);
CREATE INDEX IF NOT EXISTS idx_audit_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_sessions_creator ON attendance_sessions(created_by_user_id);

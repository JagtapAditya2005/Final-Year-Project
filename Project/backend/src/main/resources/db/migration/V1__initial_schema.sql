-- Flyway Migration V1: Initial Schema for Staff Biometric & Geofencing Attendance System

-- 1. Users table (Authentication and Roles)
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    email VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(30) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_users_username ON users(username);
CREATE INDEX idx_users_email ON users(email);
CREATE INDEX idx_users_role ON users(role);

-- 2. Staff Profiles table
CREATE TABLE staff_profiles (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    staff_code VARCHAR(50) NOT NULL UNIQUE,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(100) NOT NULL UNIQUE,
    phone VARCHAR(20),
    department VARCHAR(100),
    designation VARCHAR(100),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_staff_code ON staff_profiles(staff_code);
CREATE INDEX idx_staff_department ON staff_profiles(department);
CREATE INDEX idx_staff_is_active ON staff_profiles(is_active);

-- 3. Biometric Enrollments
CREATE TABLE biometric_enrollments (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL UNIQUE REFERENCES staff_profiles(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL DEFAULT 'NOT_ENROLLED',
    model_version VARCHAR(50),
    total_samples INT DEFAULT 0,
    face_reference_hash VARCHAR(255),
    notes TEXT,
    enrolled_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_bio_enroll_status ON biometric_enrollments(status);

-- 4. Attendance Sessions
CREATE TABLE attendance_sessions (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE NOT NULL,
    center_latitude DOUBLE PRECISION NOT NULL,
    center_longitude DOUBLE PRECISION NOT NULL,
    permitted_radius_meters DOUBLE PRECISION NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_sessions_status ON attendance_sessions(status);
CREATE INDEX idx_sessions_timerange ON attendance_sessions(start_time, end_time);

-- 5. Attendance Records
CREATE TABLE attendance_records (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES attendance_sessions(id) ON DELETE RESTRICT,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id) ON DELETE RESTRICT,
    marked_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(30) NOT NULL DEFAULT 'PRESENT',
    distance_meters DOUBLE PRECISION NOT NULL,
    confidence_score DOUBLE PRECISION NOT NULL,
    verification_method VARCHAR(50) NOT NULL DEFAULT 'BIOMETRIC_GEOFENCE',
    ip_address VARCHAR(45),
    device_info VARCHAR(255),
    remarks TEXT,
    is_corrected BOOLEAN NOT NULL DEFAULT FALSE,
    corrected_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    correction_reason TEXT,
    corrected_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uk_session_staff UNIQUE (session_id, staff_profile_id)
);

CREATE INDEX idx_attendance_session ON attendance_records(session_id);
CREATE INDEX idx_attendance_staff ON attendance_records(staff_profile_id);
CREATE INDEX idx_attendance_marked_at ON attendance_records(marked_at);
CREATE INDEX idx_attendance_status ON attendance_records(status);

-- 6. Verification Attempts (Audit log for success and security failures)
CREATE TABLE verification_attempts (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT REFERENCES attendance_sessions(id) ON DELETE SET NULL,
    staff_profile_id BIGINT REFERENCES staff_profiles(id) ON DELETE SET NULL,
    attempted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    success BOOLEAN NOT NULL,
    failure_reason VARCHAR(255),
    distance_meters DOUBLE PRECISION,
    confidence_score DOUBLE PRECISION,
    client_latitude DOUBLE PRECISION,
    client_longitude DOUBLE PRECISION,
    ip_address VARCHAR(45)
);

CREATE INDEX idx_attempts_time ON verification_attempts(attempted_at);
CREATE INDEX idx_attempts_success ON verification_attempts(success);

-- 7. Audit Logs
CREATE TABLE audit_logs (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100),
    entity_id VARCHAR(100),
    details TEXT,
    ip_address VARCHAR(45),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_created ON audit_logs(created_at);

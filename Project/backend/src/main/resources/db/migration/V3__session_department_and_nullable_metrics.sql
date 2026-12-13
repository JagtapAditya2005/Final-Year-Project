-- Flyway Migration V3: Session Department and Nullable Distance/Confidence for Default Absents

-- 1. Add department column to attendance_sessions
ALTER TABLE attendance_sessions ADD COLUMN IF NOT EXISTS department VARCHAR(100);
CREATE INDEX IF NOT EXISTS idx_sessions_department ON attendance_sessions(department);

-- 2. Allow NULL for distance_meters and confidence_score in attendance_records (for default ABSENT status)
ALTER TABLE attendance_records ALTER COLUMN distance_meters DROP NOT NULL;
ALTER TABLE attendance_records ALTER COLUMN confidence_score DROP NOT NULL;

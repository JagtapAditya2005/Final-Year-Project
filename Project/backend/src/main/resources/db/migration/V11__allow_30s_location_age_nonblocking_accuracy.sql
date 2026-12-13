-- ============================================================================
-- V11__allow_30s_location_age_nonblocking_accuracy.sql
-- Allow GPS location readings up to 30 seconds old and 30s acquisition timeout.
-- ============================================================================

ALTER TABLE attendance_policies
    ALTER COLUMN max_location_age_seconds SET DEFAULT 30,
    ALTER COLUMN gps_acquisition_timeout_ms SET DEFAULT 30000;

UPDATE attendance_policies
SET max_location_age_seconds = 30
WHERE max_location_age_seconds < 30;

UPDATE attendance_policies
SET gps_acquisition_timeout_ms = 30000
WHERE gps_acquisition_timeout_ms < 30000;

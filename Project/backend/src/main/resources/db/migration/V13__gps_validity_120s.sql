-- ============================================================================
-- V13__gps_validity_120s.sql
-- Set GPS reading validity to 120 seconds (2 minutes) and fresh GPS request
-- timeout to 4,000 ms.
-- ============================================================================

ALTER TABLE attendance_policies
    ALTER COLUMN max_location_age_seconds SET DEFAULT 120,
    ALTER COLUMN gps_acquisition_timeout_ms SET DEFAULT 4000;

UPDATE attendance_policies
SET max_location_age_seconds = 120
WHERE max_location_age_seconds < 120;

UPDATE attendance_policies
SET gps_acquisition_timeout_ms = 4000
WHERE gps_acquisition_timeout_ms > 4000;

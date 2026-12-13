-- ============================================================================
-- V10__accuracy_aware_geofencing_policy.sql
-- Configure conservative accuracy-aware geofencing parameters (50m default
-- max horizontal uncertainty for 250m campus radius, 15s max location age).
-- ============================================================================

ALTER TABLE attendance_policies
    ALTER COLUMN max_gps_accuracy_meters SET DEFAULT 50.0,
    ADD COLUMN IF NOT EXISTS max_location_age_seconds INT NOT NULL DEFAULT 15,
    ADD COLUMN IF NOT EXISTS gps_acquisition_timeout_ms INT NOT NULL DEFAULT 20000,
    ADD COLUMN IF NOT EXISTS gps_sample_count INT NOT NULL DEFAULT 4,
    ADD COLUMN IF NOT EXISTS min_location_stability_meters DOUBLE PRECISION NOT NULL DEFAULT 35.0,
    ADD COLUMN IF NOT EXISTS max_location_retries INT NOT NULL DEFAULT 3;

UPDATE attendance_policies
SET max_gps_accuracy_meters = 50.0
WHERE max_gps_accuracy_meters = 500.0;

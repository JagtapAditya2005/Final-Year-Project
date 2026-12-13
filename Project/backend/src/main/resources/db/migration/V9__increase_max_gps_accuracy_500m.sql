-- ============================================================================
-- V9__increase_max_gps_accuracy_500m.sql
-- Raise default maximum permitted GPS accuracy threshold from 100m to 500m
-- ============================================================================

ALTER TABLE attendance_policies
    ALTER COLUMN max_gps_accuracy_meters SET DEFAULT 500.0;

UPDATE attendance_policies
SET max_gps_accuracy_meters = 500.0
WHERE max_gps_accuracy_meters < 500.0;

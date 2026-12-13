-- ============================================================================
-- V8__session_gps_metadata.sql
-- Store GPS accuracy and acquisition timestamp for session perimeter centers
-- ============================================================================

ALTER TABLE attendance_sessions
    ADD COLUMN IF NOT EXISTS center_accuracy_meters DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS location_captured_at TIMESTAMP WITH TIME ZONE;

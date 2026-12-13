-- ============================================================================
-- V12__face_templates_image_filename.sql
-- Associate each persisted face embedding in face_templates with its source
-- local dataset filename and prevent duplicate records per employee + image.
-- ============================================================================

ALTER TABLE face_templates
    ADD COLUMN IF NOT EXISTS image_filename VARCHAR(255);

CREATE UNIQUE INDEX IF NOT EXISTS uq_face_templates_staff_image
    ON face_templates(staff_profile_id, image_filename)
    WHERE image_filename IS NOT NULL;

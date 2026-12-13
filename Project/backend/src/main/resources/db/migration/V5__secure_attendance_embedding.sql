-- Flyway Migration V5: Additive nullable embedding column for cosine-similarity face matching
ALTER TABLE biometric_enrollments
    ADD COLUMN IF NOT EXISTS face_embedding_json TEXT;


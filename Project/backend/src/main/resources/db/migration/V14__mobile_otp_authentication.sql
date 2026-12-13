-- Flyway Migration V14: Mobile OTP Authentication & First-Time Staff Verification

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS mobile_verified BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS mobile_verified_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN IF NOT EXISTS token_version INT NOT NULL DEFAULT 0;

ALTER TABLE password_reset_otps
    ALTER COLUMN email DROP NOT NULL,
    ALTER COLUMN otp_code DROP NOT NULL,
    ADD COLUMN IF NOT EXISTS mobile_number VARCHAR(20),
    ADD COLUMN IF NOT EXISTS purpose VARCHAR(30) NOT NULL DEFAULT 'PASSWORD_RESET',
    ADD COLUMN IF NOT EXISTS otp_hash VARCHAR(255);

CREATE INDEX IF NOT EXISTS idx_users_mobile_number ON users(mobile_number);
CREATE INDEX IF NOT EXISTS idx_otp_mobile_purpose ON password_reset_otps(mobile_number, purpose);
CREATE INDEX IF NOT EXISTS idx_otp_mobile_purpose_expires ON password_reset_otps(mobile_number, purpose, expires_at);

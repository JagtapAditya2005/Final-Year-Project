-- Flyway Migration V4: Password Reset OTPs
-- Table for storing email verification OTPs for password reset

CREATE TABLE password_reset_otps (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(100) NOT NULL,
    otp_code VARCHAR(10) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_pwd_reset_email ON password_reset_otps(email);
CREATE INDEX idx_pwd_reset_email_expires ON password_reset_otps(email, expires_at);

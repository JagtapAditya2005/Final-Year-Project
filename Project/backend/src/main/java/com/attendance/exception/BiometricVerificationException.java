package com.attendance.exception;

public class BiometricVerificationException extends RuntimeException {
    private final Double confidence;
    private final String reason;
    private final String statusCode;

    public BiometricVerificationException(String message) {
        super(message);
        this.confidence = null;
        this.reason = message;
        this.statusCode = "BIOMETRIC_VERIFICATION_FAILED";
    }

    public BiometricVerificationException(String message, Double confidence, String reason) {
        super(message);
        this.confidence = confidence;
        this.reason = reason;
        this.statusCode = "BIOMETRIC_VERIFICATION_FAILED";
    }

    public BiometricVerificationException(String message, Double confidence, String reason, String statusCode) {
        super(message);
        this.confidence = confidence;
        this.reason = reason;
        this.statusCode = statusCode != null && !statusCode.isBlank() ? statusCode : "BIOMETRIC_VERIFICATION_FAILED";
    }

    public Double getConfidence() { return confidence; }
    public String getReason() { return reason; }
    public String getStatusCode() { return statusCode; }
}

package com.attendance.service;

import com.attendance.dto.BiometricDtos.BiometricEnrollRequest;
import com.attendance.dto.BiometricDtos.BiometricEnrollResponse;
import com.attendance.dto.BiometricDtos.BiometricVerifyRequest;
import com.attendance.dto.BiometricDtos.BiometricVerifyResponse;

public interface BiometricService {

    /**
     * Verifies an uploaded face image against the expected staff member.
     *
     * @param request The verification request containing image bytes and expected staff details
     * @return BiometricVerifyResponse containing match status, confidence score, and model details
     */
    BiometricVerifyResponse verifyStaffIdentity(BiometricVerifyRequest request);

    /**
     * Enrolls face photos for a staff member, retrains the face recognition model,
     * and ensures the model is loaded and ready to predict.
     *
     * @param request The enrollment request containing staff details and base64 face images
     * @return BiometricEnrollResponse containing enrollment count, retrained classes, and accuracy
     */
    BiometricEnrollResponse enrollStaff(BiometricEnrollRequest request);

    /**
     * Checks if the underlying biometric service (e.g. FastAPI) is reachable and operational.
     */
    boolean isAvailable();

    /**
     * Returns the human-readable identifier of the provider ('fastapi' or 'mock').
     */
    String getProviderName();
}

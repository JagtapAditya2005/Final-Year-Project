package com.attendance.service;

import com.attendance.dto.BiometricDtos.BiometricVerifyRequest;
import com.attendance.dto.BiometricDtos.BiometricVerifyResponse;
import com.attendance.exception.BiometricVerificationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Set;

/**
 * ⚠️ DEVELOPMENT MOCK ADAPTER ONLY
 * This class is explicitly labelled as a DEVELOPMENT MOCK for local development and test scenarios
 * when the Python FastAPI microservice is offline or undergoing maintenance.
 * It simulates biometric results for pre-enrolled test IDs (EMP001-EMP006) and MUST NOT be used in production.
 */
@Service("mockBiometricService")
public class MockBiometricService implements BiometricService {

    private static final Logger log = LoggerFactory.getLogger(MockBiometricService.class);

    private static final Set<String> ENROLLED_TEST_STAFF = Set.of(
            "EMP001", "EMP002", "EMP003", "EMP004", "EMP005", "EMP006"
    );

    @Override
    public BiometricVerifyResponse verifyStaffIdentity(BiometricVerifyRequest request) {
        log.warn("⚠️ [DEV-MOCK] Simulating biometric verification for staff '{}'. " +
                 "This is an emulation mock for development, NOT real biometric verification.",
                request.getExpectedStaffId());

        if (request.getImageBytes() == null || request.getImageBytes().length == 0) {
            throw new BiometricVerificationException("No face image data captured. Camera feed was blank.");
        }

        // Simulate rejected/unknown face if expected staff ID is explicitly invalid or unknown
        if (!StringUtils.hasText(request.getExpectedStaffId()) ||
            "UNKNOWN".equalsIgnoreCase(request.getExpectedStaffId()) ||
            "INVALID".equalsIgnoreCase(request.getExpectedStaffId())) {

            BiometricVerifyResponse rejected = new BiometricVerifyResponse();
            rejected.setSuccess(true);
            rejected.setMatch(false);
            rejected.setFaceDetected(true);
            rejected.setVerifiedStaffId(null);
            rejected.setVerifiedStaffName("Unknown");
            rejected.setConfidence(0.2450);
            rejected.setSimilarityScore(-0.1616);
            rejected.setModelUsed("mock-facenet-vggface2");
            rejected.setLivenessPassed(false);
            rejected.setMessage("[DEV-MOCK] Face rejected as unknown or unenrolled.");
            return rejected;
        }

        // Simulate genuine enrolled match
        BiometricVerifyResponse response = new BiometricVerifyResponse();
        response.setSuccess(true);
        response.setMatch(true);
        response.setFaceDetected(true);
        response.setVerifiedStaffId(request.getExpectedStaffId());
        response.setVerifiedStaffName(request.getExpectedStaffName() != null ? request.getExpectedStaffName() : "Enrolled Staff");
        response.setConfidence(0.9412); // High genuine confidence
        response.setSimilarityScore(0.8371); // FaceNet genuine centroid cosine similarity
        response.setModelUsed("mock-facenet-vggface2");
        response.setLivenessPassed(true);
        response.setMessage("[DEV-MOCK] Simulated genuine biometric match.");

        return response;
    }

    @Override
    public com.attendance.dto.BiometricDtos.BiometricEnrollResponse enrollStaff(com.attendance.dto.BiometricDtos.BiometricEnrollRequest request) {
        log.info("⚠️ [DEV-MOCK] Simulating biometric enrollment and model retraining for staff '{}' ({})",
                request.getStaffName(), request.getStaffId());

        com.attendance.dto.BiometricDtos.BiometricEnrollResponse response = new com.attendance.dto.BiometricDtos.BiometricEnrollResponse();
        response.setSuccess(true);
        response.setStaffId(request.getStaffId());
        response.setStaffName(request.getStaffName());
        int sampleCount = request.getImagesBase64() != null && !request.getImagesBase64().isEmpty()
                ? request.getImagesBase64().size() * 5
                : 20;
        response.setSamplesEnrolled(sampleCount);
        response.setTotalImages(sampleCount);
        response.setTotalClasses(7);
        response.setClasses(java.util.List.of("Aditya", "Dnyaneshwar", "HOD_Mam", "Principal_Sir", "Sanket", "Sujay", request.getStaffName()));
        response.setTrainAccuracy(0.9950);
        response.setTestAccuracy(0.9900);
        response.setMessage("[DEV-MOCK] FaceNet model retrained and ready to predict.");
        return response;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String getProviderName() {
        return "DEV-MOCK (Local Emulation Adapter - Not Real Biometrics)";
    }
}

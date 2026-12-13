package com.attendance.secure.service;

import com.attendance.config.UserPrincipal;
import com.attendance.dto.AttendanceDtos.AttendanceResponseDto;
import com.attendance.entity.AttendanceRecord;
import com.attendance.entity.AttendanceSession;
import com.attendance.entity.BiometricEnrollment;
import com.attendance.entity.FaceTemplate;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.VerificationTiming;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.BiometricVerificationException;
import com.attendance.repository.BiometricEnrollmentRepository;
import com.attendance.repository.FaceTemplateRepository;
import com.attendance.repository.VerificationTimingRepository;
import com.attendance.secure.client.FaceClient;
import com.attendance.secure.config.SecureAttendanceProperties;
import com.attendance.secure.dto.FaceClientDtos.*;
import com.attendance.secure.dto.VerificationDtos.*;
import com.attendance.secure.service.VerificationTokenService.LocationTokenPayload;
import com.attendance.service.AttendanceProcessingService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@Service
public class FaceVerificationService {

    private static final Logger log = LoggerFactory.getLogger(FaceVerificationService.class);

    private final SecureAttendanceProperties properties;
    private final AttendanceProcessingService attendanceProcessingService;
    private final GeofenceService geofenceService;
    private final VerificationTokenService tokenService;
    private final FaceClient faceClient;
    private final BiometricEnrollmentRepository biometricEnrollmentRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FaceTemplateRepository faceTemplateRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private VerificationTimingRepository verificationTimingRepository;

    public FaceVerificationService(
            SecureAttendanceProperties properties,
            AttendanceProcessingService attendanceProcessingService,
            GeofenceService geofenceService,
            VerificationTokenService tokenService,
            FaceClient faceClient,
            BiometricEnrollmentRepository biometricEnrollmentRepository) {
        this.properties = properties;
        this.attendanceProcessingService = attendanceProcessingService;
        this.geofenceService = geofenceService;
        this.tokenService = tokenService;
        this.faceClient = faceClient;
        this.biometricEnrollmentRepository = biometricEnrollmentRepository;
    }

    public VerifyLocationResponse verifyLocation(
            Long sessionId, VerifyLocationRequest request, UserPrincipal principal, String clientIp) {
        ensureFeatureEnabled();
        geofenceService.checkRateLimit(principal.getUserId());
        StaffProfile staff = attendanceProcessingService.resolveActiveStaff(principal);
        ensureEnrolled(staff);
        AttendanceSession session = attendanceProcessingService.validateSessionForStaff(
                sessionId, staff, request.getLat(), request.getLng(), clientIp);
        String reqType = StringUtils.hasText(request.getRequestType()) ? request.getRequestType().toUpperCase() : "CHECK_IN";
        attendanceProcessingService.ensureAllowedForRequestType(
                session, staff, reqType, request.getLat(), request.getLng(), clientIp);

        GeofenceService.GeofenceValidationResult result;
        try {
            geofenceService.checkSuspiciousLocationJump(staff, request.getLat(), request.getLng());
            result = geofenceService.validateLocationWithinSessionDetailed(
                    session, request.getLat(), request.getLng(), request.getClientTimestamp());
        } catch (RuntimeException ex) {
            attendanceProcessingService.recordAttempt(
                    session, staff, false, ex.getMessage(), null, null,
                    request.getLat(), request.getLng(), clientIp);
            throw ex;
        }

        var issued = tokenService.issueLocationToken(
                principal.getUserId(), session.getId(), result.distanceMeters(), request.getLat(), request.getLng());

        VerifyLocationResponse resp = new VerifyLocationResponse(
                true,
                issued.token(),
                result.distanceMeters(),
                result.permittedRadiusMeters(),
                issued.expiresAt(),
                "Location verified inside campus geofence."
        );
        resp.setDistanceCheckPassed(true);
        resp.setLocationTimestampMs(request.getClientTimestamp());
        resp.setLocationAgeMs(result.locationAgeMs());
        return resp;
    }

    public SecureVerifyFaceResponse verifySequenceAndMatch(
            Long sessionId,
            String locationToken,
            List<MultipartFile> frames,
            String metaJson,
            UserPrincipal principal,
            String deviceInfo,
            String clientIp) {
        return verifySequenceAndMatch(
                sessionId, locationToken, frames, metaJson,
                "CHECK_IN", null, principal, deviceInfo, clientIp);
    }

    public SecureVerifyFaceResponse verifySequenceAndMatch(
            Long sessionId,
            String locationToken,
            List<MultipartFile> frames,
            String metaJson,
            String requestType,
            Integer cameraCaptureMs,
            UserPrincipal principal,
            String deviceInfo,
            String clientIp) {

        long totalStartNs = System.nanoTime();
        String verifSessionId = UUID.randomUUID().toString();
        String reqType = StringUtils.hasText(requestType) ? requestType.toUpperCase() : "CHECK_IN";

        ensureFeatureEnabled();
        StaffProfile staff = attendanceProcessingService.resolveActiveStaff(principal);
        ensureEnrolled(staff);
        AttendanceSession session = attendanceProcessingService.validateSessionForStaff(
                sessionId, staff, null, null, clientIp);
        Optional<AttendanceRecord> existingOpt = attendanceProcessingService.ensureAllowedForRequestType(
                session, staff, reqType, null, null, clientIp);

        // Atomically consume single-use geofence locationToken to prevent replay attacks
        long geoStartNs = System.nanoTime();
        LocationTokenPayload locPayload = tokenService.consumeLocationToken(
                locationToken, principal.getUserId(), session.getId());
        int geofenceMs = (int) Math.max(1, (System.nanoTime() - geoStartNs) / 1_000_000L);

        if (frames == null || frames.size() < 5) {
            throw new BadRequestException("At least 5 live camera frames are required for passive anti-spoofing.");
        }

        String enrolledTemplatesJson = loadEmployeeTemplatesJson(staff);
        AnalyzeSequenceResponse seqResp = faceClient.passiveVerify(
                frames, metaJson, staff.getStaffCode(), staff.getFirstName(), enrolledTemplatesJson);

        Map<String, Double> mlTimings = seqResp.getTimingsMs();
        String antispoofStatus = seqResp.getAntispoofStatus();
        String mlVerificationStatus = seqResp.getVerificationStatus();
        Boolean mlMatch = seqResp.getMatch();

        Map<String, Object> checksMap = new LinkedHashMap<>();
        if (seqResp.getChecks() != null) {
            seqResp.getChecks().forEach((k, v) -> checksMap.put(k, Map.of(
                    "passed", v.isPassed(),
                    "code", v.getCode() != null ? v.getCode() : "",
                    "value", v.getValue() != null ? v.getValue() : ""
            )));
        }

        boolean passiveLivePassed = seqResp.isLivenessPassed()
                && ("LIVE".equalsIgnoreCase(antispoofStatus) || antispoofStatus == null);
        if (!passiveLivePassed || "SPOOF".equalsIgnoreCase(antispoofStatus) || "UNCERTAIN".equalsIgnoreCase(antispoofStatus)) {
            String failureCode = resolvePassiveFailureCode(mlVerificationStatus, antispoofStatus);
            String reason = buildPassiveFailureReason(failureCode, seqResp.getChecks());
            attendanceProcessingService.recordAttempt(
                    session, staff, false, reason, locPayload.distanceMeters(), seqResp.getLivenessScore(),
                    locPayload.lat(), locPayload.lng(), clientIp);
            saveVerificationTiming(verifSessionId, staff, session, reqType, failureCode,
                    cameraCaptureMs, mlTimings, geofenceMs, 0, totalStartNs);
            throw new BiometricVerificationException(reason, seqResp.getLivenessScore(), reason, failureCode);
        }

        double livenessScore = seqResp.getLivenessScore();
        List<Double> candidateEmbedding = seqResp.getNeutralEmbedding();
        IdentifyResponse inlineIdentity = seqResp.getIdentity();

        MatchResult matchResult = matchStaffIdentityStrict1To1(staff, candidateEmbedding, inlineIdentity, mlVerificationStatus, mlMatch);
        if (!matchResult.matched()) {
            String reason = matchResult.status() + ": " + matchResult.detail();
            attendanceProcessingService.recordAttempt(
                    session, staff, false, reason, locPayload.distanceMeters(), matchResult.score(),
                    locPayload.lat(), locPayload.lng(), clientIp);
            saveVerificationTiming(verifSessionId, staff, session, reqType, matchResult.status(),
                    cameraCaptureMs, mlTimings, geofenceMs, 0, totalStartNs);
            throw new BiometricVerificationException(reason, matchResult.score(), reason, matchResult.status());
        }

        long dbStartNs = System.nanoTime();
        AttendanceResponseDto saved;
        if ("CHECK_OUT".equals(reqType)) {
            AttendanceRecord existing = existingOpt.orElseThrow(
                    () -> new BadRequestException("Cannot check out before checking in."));
            saved = attendanceProcessingService.persistCheckOut(
                    session,
                    staff,
                    existing,
                    locPayload.distanceMeters(),
                    matchResult.score(),
                    locPayload.lat(),
                    locPayload.lng(),
                    "Check-out verified via Geofence + Multi-Modal Liveness + FaceNet",
                    clientIp,
                    verifSessionId
            );
        } else {
            saved = attendanceProcessingService.persistVerifiedAttendance(
                    session,
                    staff,
                    existingOpt,
                    locPayload.distanceMeters(),
                    matchResult.score(),
                    locPayload.lat(),
                    locPayload.lng(),
                    "SECURE_LIVENESS_BIOMETRIC_GEOFENCE",
                    deviceInfo,
                    "Attendance verified via Geofence + Multi-Modal Liveness + FaceNet",
                    clientIp,
                    verifSessionId
            );
        }
        int dbSaveMs = (int) Math.max(1, (System.nanoTime() - dbStartNs) / 1_000_000L);
        Map<String, Integer> timingsMap = saveVerificationTiming(
                verifSessionId, staff, session, reqType, "VERIFIED",
                cameraCaptureMs, mlTimings, geofenceMs, dbSaveMs, totalStartNs);

        SecureVerifyFaceResponse response = new SecureVerifyFaceResponse();
        response.setVerified(true);
        response.setLivenessPassed(true);
        response.setAntispoofStatus(StringUtils.hasText(antispoofStatus) ? antispoofStatus : "LIVE");
        response.setAntispoofDetails(seqResp.getAntispoofDetails());
        response.setLivenessScore(livenessScore);
        response.setMatchScore(matchResult.score());
        response.setMatchMethod(matchResult.method());
        response.setAttendanceId(saved.getId());
        response.setSessionId(saved.getSessionId());
        response.setStaffCode(saved.getStaffCode());
        response.setStaffName(saved.getStaffName());
        response.setDistanceMeters(saved.getDistanceMeters());
        response.setMarkedAt(saved.getMarkedAt());
        response.setCheckOutAt(saved.getCheckOutAt());
        response.setWorkedMinutes(saved.getWorkedMinutes());
        response.setLate(saved.isLate());
        response.setLateMinutes(saved.getLateMinutes());
        response.setEarlyLeave(saved.isEarlyLeave());
        response.setEarlyLeaveMinutes(saved.getEarlyLeaveMinutes());
        response.setHalfDay(saved.isHalfDay());
        response.setRequestType(reqType);
        response.setVerificationStatus("VERIFIED");
        response.setVerificationSessionId(verifSessionId);
        response.setTimingsMs(timingsMap);
        response.setLivenessChecks(checksMap);
        response.setMessage("CHECK_OUT".equals(reqType)
                ? "Check-out verified and recorded successfully."
                : "Attendance verified and recorded successfully.");
        return response;
    }

    private void ensureEnrolled(StaffProfile staff) {
        Optional<BiometricEnrollment> enrollmentOpt = biometricEnrollmentRepository.findByStaffProfileId(staff.getId());
        if (enrollmentOpt.isEmpty()
                || enrollmentOpt.get().getStatus() != com.attendance.entity.EnrollmentStatus.ENROLLED
                || enrollmentOpt.get().getDeletedAt() != null) {
            throw new BiometricVerificationException(
                    "NOT_ENROLLED: Staff biometric enrollment is required before attendance verification.",
                    0.0,
                    "NOT_ENROLLED"
            );
        }
    }

    private String loadEmployeeTemplatesJson(StaffProfile staff) {
        List<List<Double>> templates = new ArrayList<>();
        if (faceTemplateRepository != null) {
            for (FaceTemplate ft : faceTemplateRepository.findByStaffProfileIdAndActiveTrueOrderByIdAsc(staff.getId())) {
                List<Double> parsed = parseEmbeddingJson(ft.getEmbeddingJson());
                if (!parsed.isEmpty()) {
                    templates.add(parsed);
                }
            }
        }
        Optional<BiometricEnrollment> enrollmentOpt = biometricEnrollmentRepository.findByStaffProfileId(staff.getId());
        if (enrollmentOpt.isPresent() && StringUtils.hasText(enrollmentOpt.get().getFaceEmbeddingJson())) {
            List<Double> primary = parseEmbeddingJson(enrollmentOpt.get().getFaceEmbeddingJson());
            if (!primary.isEmpty()) {
                templates.add(primary);
            }
        }
        if (templates.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(templates);
        } catch (Exception ex) {
            return null;
        }
    }

    private MatchResult matchStaffIdentityStrict1To1(
            StaffProfile staff,
            List<Double> candidateEmbedding,
            IdentifyResponse inlineIdentity,
            String mlVerificationStatus,
            Boolean mlMatch) {
        // 1. Compare directly against stored DB templates/embedding for THIS employee ONLY
        List<List<Double>> enrolledTemplates = new ArrayList<>();
        if (faceTemplateRepository != null) {
            for (FaceTemplate ft : faceTemplateRepository.findByStaffProfileIdAndActiveTrueOrderByIdAsc(staff.getId())) {
                List<Double> vec = parseEmbeddingJson(ft.getEmbeddingJson());
                if (!vec.isEmpty()) enrolledTemplates.add(vec);
            }
        }
        Optional<BiometricEnrollment> enrollmentOpt = biometricEnrollmentRepository.findByStaffProfileId(staff.getId());
        if (enrollmentOpt.isPresent() && StringUtils.hasText(enrollmentOpt.get().getFaceEmbeddingJson())) {
            List<Double> vec = parseEmbeddingJson(enrollmentOpt.get().getFaceEmbeddingJson());
            if (!vec.isEmpty()) enrolledTemplates.add(vec);
        }

        if (!enrolledTemplates.isEmpty()) {
            if (candidateEmbedding == null || candidateEmbedding.isEmpty()) {
                return new MatchResult(false, 0.0, "EMBEDDING_COSINE_1TO1", "NOT_VERIFIED", "Missing live embedding.");
            }
            double bestSim = -1.0;
            for (List<Double> tmpl : enrolledTemplates) {
                if (candidateEmbedding.size() == tmpl.size()) {
                    double sim = cosineSimilarity(candidateEmbedding, tmpl);
                    if (sim > bestSim) bestSim = sim;
                }
            }
            if (bestSim >= properties.getMatchThreshold()) {
                return new MatchResult(true, round4(bestSim), "EMBEDDING_COSINE_1TO1", "VERIFIED", "Cosine similarity passed");
            }
            String status = bestSim >= (properties.getMatchThreshold() - 0.12) ? "LOW_CONFIDENCE" : "NOT_VERIFIED";
            return new MatchResult(false, round4(Math.max(0.0, bestSim)), "EMBEDDING_COSINE_1TO1", status,
                    "Face does not match the requested employee.");
        }

        // 2. Strict 1:1 result returned by face-service for expected_staff_id (never global 1:N)
        if ("NOT_ENROLLED".equals(mlVerificationStatus)) {
            return new MatchResult(false, 0.0, "FACENET_1TO1", "NOT_ENROLLED", "Requested employee is not enrolled.");
        }
        if (inlineIdentity != null) {
            boolean matched = Boolean.TRUE.equals(mlMatch)
                    || (inlineIdentity.isVerified()
                    && inlineIdentity.getStaffId() != null
                    && inlineIdentity.getStaffId().equalsIgnoreCase(staff.getStaffCode()));
            double score = Math.max(inlineIdentity.getSimilarityScore(), inlineIdentity.getConfidence());
            if (!matched) {
                String status = "LOW_CONFIDENCE".equals(mlVerificationStatus) ? "LOW_CONFIDENCE" : "NOT_VERIFIED";
                return new MatchResult(false, round4(score), "FACENET_1TO1", status,
                        "Face does not match the requested employee.");
            }
            return new MatchResult(true, round4(score), "FACENET_1TO1", "VERIFIED", "Matched against requested FaceNet profile");
        }

        return new MatchResult(false, 0.0, "FACENET_1TO1", "NOT_ENROLLED",
                "No enrolled biometric template found for this employee.");
    }

    private Map<String, Integer> saveVerificationTiming(
            String verificationSessionId,
            StaffProfile staff,
            AttendanceSession session,
            String requestType,
            String outcome,
            Integer cameraCaptureMs,
            Map<String, Double> mlTimings,
            int geofenceMs,
            int dbSaveMs,
            long totalStartNs) {
        int faceDetMs = mlTimings != null && mlTimings.get("face_detection_ms") != null ? mlTimings.get("face_detection_ms").intValue() : 0;
        int livenessMs = mlTimings != null && mlTimings.get("liveness_ms") != null ? mlTimings.get("liveness_ms").intValue() : 0;
        int embeddingMs = mlTimings != null && mlTimings.get("embedding_ms") != null ? mlTimings.get("embedding_ms").intValue() : 0;
        int matchingMs = mlTimings != null && mlTimings.get("matching_ms") != null ? mlTimings.get("matching_ms").intValue() : 0;
        int serverTotalMs = (int) Math.max(1, (System.nanoTime() - totalStartNs) / 1_000_000L);
        int totalWithCamMs = serverTotalMs + (cameraCaptureMs != null ? Math.max(0, cameraCaptureMs) : 0);

        if (verificationTimingRepository != null) {
            VerificationTiming vt = new VerificationTiming();
            vt.setVerificationSessionId(verificationSessionId);
            vt.setStaffProfile(staff);
            vt.setSession(session);
            vt.setRequestType(requestType);
            vt.setOutcome(outcome);
            vt.setCameraCaptureMs(cameraCaptureMs);
            vt.setFaceDetectionMs(faceDetMs);
            vt.setLivenessMs(livenessMs);
            vt.setEmbeddingMs(embeddingMs);
            vt.setMatchingMs(matchingMs);
            vt.setGeofenceMs(geofenceMs);
            vt.setDbSaveMs(dbSaveMs);
            vt.setTotalMs(totalWithCamMs);
            verificationTimingRepository.save(vt);
        }

        Map<String, Integer> map = new LinkedHashMap<>();
        if (cameraCaptureMs != null) map.put("cameraCaptureMs", cameraCaptureMs);
        map.put("faceDetectionMs", faceDetMs);
        map.put("livenessMs", livenessMs);
        map.put("embeddingMs", embeddingMs);
        map.put("matchingMs", matchingMs);
        map.put("geofenceMs", geofenceMs);
        map.put("dbSaveMs", dbSaveMs);
        map.put("serverTotalMs", serverTotalMs);
        map.put("totalMs", totalWithCamMs);
        return map;
    }

    private String resolvePassiveFailureCode(String verificationStatus, String antispoofStatus) {
        if (StringUtils.hasText(verificationStatus) && !"LIVE".equalsIgnoreCase(verificationStatus)) {
            return verificationStatus.toUpperCase();
        }
        if (StringUtils.hasText(antispoofStatus) && !"LIVE".equalsIgnoreCase(antispoofStatus)) {
            return antispoofStatus.toUpperCase();
        }
        return "LIVENESS_FAILED";
    }

    private String buildPassiveFailureReason(String code, Map<String, LivenessCheckDetail> checks) {
        return switch (code) {
            case "NOT_ENROLLED" -> "NOT_ENROLLED: Employee is not enrolled for biometric verification.";
            case "SPOOF" -> "SPOOF: Presentation attack detected (photo or screen replay). Present your live face directly to the camera.";
            case "UNCERTAIN" -> "UNCERTAIN: Liveness check could not reach confident verification. Adjust lighting and hold steady to retry.";
            case "FACE_NOT_DETECTED" -> "FACE_NOT_DETECTED: No clear face was detected. Center your face inside the camera frame and retry.";
            case "FACE_QUALITY_FAILED" -> {
                String subCode = checks != null && checks.get("face_quality") != null
                        ? checks.get("face_quality").getCode()
                        : (checks != null && checks.get("face_presence") != null ? checks.get("face_presence").getCode() : "QUALITY_LOW");
                yield "FACE_QUALITY_FAILED (" + subCode + "): Ensure only one sharp, well-lit face fills the guide and retry.";
            }
            default -> buildLivenessFailureReason(checks);
        };
    }

    private String buildLivenessFailureReason(Map<String, LivenessCheckDetail> checks) {
        if (checks == null || checks.isEmpty()) {
            return "Passive liveness check failed. Ensure good lighting and look directly at the camera.";
        }
        for (Map.Entry<String, LivenessCheckDetail> entry : checks.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isPassed()) {
                return String.format("Passive liveness failed (%s: %s)", entry.getKey(), entry.getValue().getCode());
            }
        }
        return "Passive liveness check failed.";
    }

    private List<Double> parseEmbeddingJson(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            log.warn("Could not parse stored face_embedding_json: {}", ex.getMessage());
            return List.of();
        }
    }

    static double cosineSimilarity(List<Double> a, List<Double> b) {
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.size(); i++) {
            double va = a.get(i);
            double vb = b.get(i);
            dot += va * vb;
            normA += va * va;
            normB += vb * vb;
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom > 1e-9 ? dot / denom : 0.0;
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private void ensureFeatureEnabled() {
        if (!properties.isEnabled()) {
            throw new BadRequestException("Secure liveness attendance flow is currently disabled.");
        }
    }

    private record MatchResult(boolean matched, double score, String method, String status, String detail) {}
}


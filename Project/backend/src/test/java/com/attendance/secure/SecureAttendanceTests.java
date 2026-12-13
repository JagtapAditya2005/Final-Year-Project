package com.attendance.secure;

import com.attendance.entity.AttendanceSession;
import com.attendance.entity.BiometricEnrollment;
import com.attendance.entity.StaffProfile;
import com.attendance.repository.AttendanceRecordRepository;
import com.attendance.repository.AttendanceSessionRepository;
import com.attendance.repository.BiometricEnrollmentRepository;
import com.attendance.repository.StaffProfileRepository;
import com.attendance.repository.VerificationAttemptRepository;
import com.attendance.secure.client.FaceClient;
import com.attendance.secure.config.SecureAttendanceProperties;
import com.attendance.secure.dto.FaceClientDtos.AnalyzeSequenceResponse;
import com.attendance.secure.dto.FaceClientDtos.LivenessCheckDetail;
import com.attendance.service.EmailService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecureAttendanceTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AttendanceSessionRepository sessionRepository;

    @Autowired
    private StaffProfileRepository staffProfileRepository;

    @Autowired
    private BiometricEnrollmentRepository enrollmentRepository;

    @Autowired
    private AttendanceRecordRepository attendanceRecordRepository;

    @Autowired
    private VerificationAttemptRepository verificationAttemptRepository;

    @Autowired
    private SecureAttendanceProperties properties;

    @MockBean
    private FaceClient faceClient;

    @MockBean
    private EmailService emailService;

    private String staffJwt;
    private Long sessionId;
    private double sessionLat;
    private double sessionLng;
    private List<Double> unitEmbedding;

    @BeforeEach
    void setup() throws Exception {
        properties.setEnabled(true);
        attendanceRecordRepository.deleteAll();
        verificationAttemptRepository.deleteAll();

        AttendanceSession session = sessionRepository.findAll().stream().findFirst().orElseThrow();
        sessionId = session.getId();
        sessionLat = session.getCenterLatitude();
        sessionLng = session.getCenterLongitude();

        unitEmbedding = new ArrayList<>(Collections.nCopies(512, 0.0));
        unitEmbedding.set(0, 1.0);
        StaffProfile sujay = staffProfileRepository.findByStaffCode("EMP004").orElseThrow();
        BiometricEnrollment enrollment = enrollmentRepository.findByStaffProfileId(sujay.getId()).orElseThrow();
        enrollment.setFaceEmbeddingJson(objectMapper.writeValueAsString(unitEmbedding));
        enrollmentRepository.save(enrollment);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "sujay", "password", "Staff@123"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        staffJwt = loginJson.path("data").path("token").asText();
    }

    @Test
    @DisplayName("Location gate accepts inside geofence and rejects outside geofence or stale timestamp")
    void testLocationGateInsideOutsideAndStale() throws Exception {
        // Inside geofence
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 12.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified", is(true)))
                .andExpect(jsonPath("$.data.locationToken", not(emptyString())));

        // Outside geofence (~50 km away)
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat + 0.5,
                                "lng", sessionLng + 0.5,
                                "accuracyM", 12.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("GEOFENCE_VIOLATION")));

        // Stale timestamp (> 1 hour old)
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 12.0,
                                "clientTimestamp", System.currentTimeMillis() - 3_600_000L
                        ))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Location gate allows 0-120s freshness inside radius and rejects >120s stale or outside radius")
    void testLocationGateDiagnosticAccuracyAndGeofenceRadius() throws Exception {
        long now = System.currentTimeMillis();

        // 1. 5s old inside -> PASS
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat + 0.001,
                                "lng", sessionLng,
                                "clientTimestamp", now - 5_000L
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified", is(true)))
                .andExpect(jsonPath("$.data.distanceCheckPassed", is(true)));

        // 2. 60s old (within 120s limit) inside -> PASS
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "clientTimestamp", now - 60_000L
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified", is(true)));

        // 3. 125s old (> 120s limit) -> REJECT as stale (400)
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "clientTimestamp", now - 125_000L
                        ))))
                .andExpect(status().isBadRequest());

        // 5. Future timestamp (+30s) -> REJECT (400)
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "clientTimestamp", now + 30_000L
                        ))))
                .andExpect(status().isBadRequest());

        // 6. Location outside 250m (~333m north) -> GEOFENCE_VIOLATION
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat + 0.003,
                                "lng", sessionLng,
                                "clientTimestamp", now
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("GEOFENCE_VIOLATION")))
                .andExpect(jsonPath("$.details.distanceCheckPassed", is(false)));
    }

    @Test
    @DisplayName("Full passive dual-gate flow records attendance and blocks token replay and duplicates")
    void testDualGateSequenceAndReplayProtection() throws Exception {
        // 1. Verify location
        MvcResult locRes = mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 15.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String locationToken = objectMapper.readTree(locRes.getResponse().getContentAsString())
                .path("data").path("locationToken").asText();

        // 2. Mock FaceClient passive CNN LIVE + matching embedding
        AnalyzeSequenceResponse seqResp = new AnalyzeSequenceResponse();
        seqResp.setAntispoofStatus("LIVE");
        seqResp.setLivenessPassed(true);
        seqResp.setLivenessScore(0.95);
        seqResp.setContinuityOk(true);
        seqResp.setVerificationStatus("VERIFIED");
        seqResp.setMatch(true);
        seqResp.setNeutralEmbedding(unitEmbedding);
        LivenessCheckDetail okDetail = new LivenessCheckDetail();
        okDetail.setPassed(true);
        okDetail.setCode("OK");
        seqResp.setChecks(Map.of("passive_antispoof", okDetail));
        when(faceClient.passiveVerify(any(), any(), any(), any(), any())).thenReturn(seqResp);

        String metaJson = objectMapper.writeValueAsString(Map.of(
                "timestamps_ms", List.of(0, 140, 280, 420, 560, 700),
                "mode", "PASSIVE_CNN"
        ));

        MockMultipartFile f0 = new MockMultipartFile("frames", "f0.jpg", "image/jpeg", new byte[]{1, 2, 3});

        // Submit verify-face -> 201 Created
        mockMvc.perform(multipart("/api/sessions/{id}/verify-face", sessionId)
                        .file(f0).file(f0).file(f0).file(f0).file(f0).file(f0)
                        .param("locationToken", locationToken)
                        .param("meta", metaJson)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.verified", is(true)))
                .andExpect(jsonPath("$.data.livenessPassed", is(true)))
                .andExpect(jsonPath("$.data.antispoofStatus", is("LIVE")))
                .andExpect(jsonPath("$.data.staffCode", is("EMP004")));

        // 3. Duplicate on same session is rejected with 409 Conflict
        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 10.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Passive SPOOF & UNCERTAIN rejections return 422, prevent token reuse, and create zero ABSENT rows")
    void testSpoofAndUncertainRejectionAndTokenConsumption() throws Exception {
        MvcResult locRes = mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 10.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String locationToken = objectMapper.readTree(locRes.getResponse().getContentAsString())
                .path("data").path("locationToken").asText();

        AnalyzeSequenceResponse spoofResp = new AnalyzeSequenceResponse();
        spoofResp.setAntispoofStatus("SPOOF");
        spoofResp.setVerificationStatus("SPOOF");
        spoofResp.setLivenessPassed(false);
        spoofResp.setLivenessScore(0.08);
        LivenessCheckDetail spoofDetail = new LivenessCheckDetail();
        spoofDetail.setPassed(false);
        spoofDetail.setCode("CNN_SPOOF_DETECTED");
        spoofResp.setChecks(Map.of("passive_antispoof", spoofDetail));
        when(faceClient.passiveVerify(any(), any(), any(), any(), any())).thenReturn(spoofResp);

        String metaJson = objectMapper.writeValueAsString(Map.of(
                "timestamps_ms", List.of(0, 140, 280, 420, 560, 700),
                "mode", "PASSIVE_CNN"
        ));
        MockMultipartFile f0 = new MockMultipartFile("frames", "f0.jpg", "image/jpeg", new byte[]{1, 2, 3});

        mockMvc.perform(multipart("/api/sessions/{id}/verify-face", sessionId)
                        .file(f0).file(f0).file(f0).file(f0).file(f0).file(f0)
                        .param("locationToken", locationToken)
                        .param("meta", metaJson)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error", is("SPOOF")));

        // Zero ABSENT records created on failed spoof check
        assertTrue(attendanceRecordRepository.findAll().isEmpty());

        // Reusing the same locationToken must fail (400 Bad Request)
        mockMvc.perform(multipart("/api/sessions/{id}/verify-face", sessionId)
                        .file(f0).file(f0).file(f0).file(f0).file(f0).file(f0)
                        .param("locationToken", locationToken)
                        .param("meta", metaJson)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isBadRequest());

        // UNCERTAIN must also reject with 422 UNCERTAIN (never treated as LIVE)
        MvcResult locRes2 = mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 10.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String locationToken2 = objectMapper.readTree(locRes2.getResponse().getContentAsString())
                .path("data").path("locationToken").asText();

        AnalyzeSequenceResponse uncertainResp = new AnalyzeSequenceResponse();
        uncertainResp.setAntispoofStatus("UNCERTAIN");
        uncertainResp.setVerificationStatus("UNCERTAIN");
        uncertainResp.setLivenessPassed(false);
        uncertainResp.setLivenessScore(0.49);
        when(faceClient.passiveVerify(any(), any(), any(), any(), any())).thenReturn(uncertainResp);

        mockMvc.perform(multipart("/api/sessions/{id}/verify-face", sessionId)
                        .file(f0).file(f0).file(f0).file(f0).file(f0).file(f0)
                        .param("locationToken", locationToken2)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error", is("UNCERTAIN")));
        assertTrue(attendanceRecordRepository.findAll().isEmpty());
    }

    @Test
    @DisplayName("Feature flag OFF disables secure endpoints while original /api/v1/attendance/mark keeps working")
    void testFeatureFlagOffPreservesOriginalFlow() throws Exception {
        properties.setEnabled(false);

        mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lat", sessionLat,
                                "lng", sessionLng,
                                "accuracyM", 10.0,
                                "clientTimestamp", System.currentTimeMillis()
                        ))))
                .andExpect(status().isBadRequest());

        String dummyImg = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3, 4});
        mockMvc.perform(post("/api/v1/attendance/mark")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sessionId", sessionId,
                                "latitude", sessionLat,
                                "longitude", sessionLng,
                                "accuracyMeters", 10.0,
                                "imageBase64", dummyImg
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.staffCode", is("EMP004")));
    }

    @Test
    @DisplayName("Check-in followed by check-out records workedMinutes and stage timings")
    void testCheckInAndCheckOutWithTimings() throws Exception {
        // 1. Check-in
        String locToken1 = objectMapper.readTree(
                mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                                .header("Authorization", "Bearer " + staffJwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "lat", sessionLat, "lng", sessionLng,
                                        "accuracyM", 10.0, "clientTimestamp", System.currentTimeMillis(),
                                        "requestType", "CHECK_IN"))))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .path("data").path("locationToken").asText();

        AnalyzeSequenceResponse okSeq = new AnalyzeSequenceResponse();
        okSeq.setAntispoofStatus("LIVE");
        okSeq.setLivenessPassed(true);
        okSeq.setLivenessScore(0.96);
        okSeq.setContinuityOk(true);
        okSeq.setNeutralEmbedding(unitEmbedding);
        okSeq.setVerificationStatus("VERIFIED");
        okSeq.setMatch(true);
        okSeq.setTimingsMs(Map.of("face_detection_ms", 85.0, "liveness_ms", 42.0, "embedding_ms", 180.0, "matching_ms", 1.0));
        when(faceClient.passiveVerify(any(), any(), any(), any(), any())).thenReturn(okSeq);

        String meta1 = objectMapper.writeValueAsString(Map.of(
                "timestamps_ms", List.of(0, 140, 280, 420, 560, 700),
                "mode", "PASSIVE_CNN"));
        MockMultipartFile f0 = new MockMultipartFile("frames", "f0.jpg", "image/jpeg", new byte[]{1, 2, 3});

        mockMvc.perform(multipart("/api/sessions/{id}/verify-face", sessionId)
                        .file(f0).file(f0).file(f0).file(f0).file(f0).file(f0)
                        .param("locationToken", locToken1)
                        .param("requestType", "CHECK_IN")
                        .param("cameraCaptureMs", "950")
                        .param("meta", meta1)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.requestType", is("CHECK_IN")))
                .andExpect(jsonPath("$.data.antispoofStatus", is("LIVE")))
                .andExpect(jsonPath("$.data.verificationStatus", is("VERIFIED")))
                .andExpect(jsonPath("$.data.timingsMs.totalMs", greaterThan(0)));

        // 2. Check-out
        String locToken2 = objectMapper.readTree(
                mockMvc.perform(post("/api/sessions/{id}/verify-location", sessionId)
                                .header("Authorization", "Bearer " + staffJwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "lat", sessionLat, "lng", sessionLng,
                                        "accuracyM", 10.0, "clientTimestamp", System.currentTimeMillis(),
                                        "requestType", "CHECK_OUT"))))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .path("data").path("locationToken").asText();

        String meta2 = objectMapper.writeValueAsString(Map.of(
                "timestamps_ms", List.of(0, 140, 280, 420, 560, 700),
                "mode", "PASSIVE_CNN"));

        mockMvc.perform(multipart("/api/sessions/{id}/verify-face", sessionId)
                        .file(f0).file(f0).file(f0).file(f0).file(f0).file(f0)
                        .param("locationToken", locToken2)
                        .param("requestType", "CHECK_OUT")
                        .param("meta", meta2)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.requestType", is("CHECK_OUT")))
                .andExpect(jsonPath("$.data.checkOutAt", notNullValue()))
                .andExpect(jsonPath("$.data.workedMinutes", greaterThanOrEqualTo(0)));
    }
}


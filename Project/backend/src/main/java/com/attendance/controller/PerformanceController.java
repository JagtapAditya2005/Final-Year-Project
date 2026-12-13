package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.entity.VerificationTiming;
import com.attendance.repository.VerificationTimingRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

@RestController
@RequestMapping("/api/v1/performance")
@Tag(name = "Performance Telemetry", description = "Stage-by-stage verification latency monitoring")
public class PerformanceController {
    private final VerificationTimingRepository timingRepository;

    public PerformanceController(VerificationTimingRepository timingRepository) {
        this.timingRepository = timingRepository;
    }

    @GetMapping("/timings")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRecentTimings() {
        List<VerificationTiming> rows = timingRepository.findTop50ByOrderByCreatedAtDesc();
        double avgTotal = rows.stream().mapToInt(VerificationTiming::getTotalMs).average().orElse(0.0);
        double avgFaceDet = rows.stream().filter(r -> r.getFaceDetectionMs() != null).mapToInt(VerificationTiming::getFaceDetectionMs).average().orElse(0.0);
        double avgLiveness = rows.stream().filter(r -> r.getLivenessMs() != null).mapToInt(VerificationTiming::getLivenessMs).average().orElse(0.0);
        double avgEmbed = rows.stream().filter(r -> r.getEmbeddingMs() != null).mapToInt(VerificationTiming::getEmbeddingMs).average().orElse(0.0);
        double avgMatch = rows.stream().filter(r -> r.getMatchingMs() != null).mapToInt(VerificationTiming::getMatchingMs).average().orElse(0.0);

        List<Map<String, Object>> items = new ArrayList<>();
        for (VerificationTiming vt : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", vt.getId());
            m.put("verificationSessionId", vt.getVerificationSessionId());
            m.put("staffCode", vt.getStaffProfile() != null ? vt.getStaffProfile().getStaffCode() : null);
            m.put("requestType", vt.getRequestType());
            m.put("outcome", vt.getOutcome());
            m.put("cameraCaptureMs", vt.getCameraCaptureMs());
            m.put("faceDetectionMs", vt.getFaceDetectionMs());
            m.put("livenessMs", vt.getLivenessMs());
            m.put("embeddingMs", vt.getEmbeddingMs());
            m.put("matchingMs", vt.getMatchingMs());
            m.put("geofenceMs", vt.getGeofenceMs());
            m.put("dbSaveMs", vt.getDbSaveMs());
            m.put("totalMs", vt.getTotalMs());
            m.put("createdAt", vt.getCreatedAt());
            items.add(m);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("count", rows.size());
        summary.put("avgTotalMs", Math.round(avgTotal * 10.0) / 10.0);
        summary.put("avgFaceDetectionMs", Math.round(avgFaceDet * 10.0) / 10.0);
        summary.put("avgLivenessMs", Math.round(avgLiveness * 10.0) / 10.0);
        summary.put("avgEmbeddingMs", Math.round(avgEmbed * 10.0) / 10.0);
        summary.put("avgMatchingMs", Math.round(avgMatch * 10.0) / 10.0);
        summary.put("recent", items);

        return ResponseEntity.ok(ApiResponse.success(summary));
    }
}

package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.User;
import com.attendance.exception.BadRequestException;
import com.attendance.repository.UserRepository;
import com.attendance.service.AttendanceCorrectionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/attendance-corrections")
@Tag(name = "Attendance Corrections", description = "Staff correction requests and Admin/Teacher approval workflow")
public class CorrectionController {
    private final AttendanceCorrectionService correctionService;
    private final UserRepository userRepository;

    public CorrectionController(AttendanceCorrectionService correctionService, UserRepository userRepository) {
        this.correctionService = correctionService;
        this.userRepository = userRepository;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> submitCorrection(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, Object> body) {
        if (principal == null || principal.getStaffProfileId() == null) {
            throw new BadRequestException("Staff profile required.");
        }
        Long recordId = Long.valueOf(body.get("attendanceRecordId").toString());
        AttendanceStatus requestedStatus = AttendanceStatus.valueOf(body.get("requestedStatus").toString());
        OffsetDateTime reqIn = body.get("requestedCheckInAt") != null ? OffsetDateTime.parse(body.get("requestedCheckInAt").toString()) : null;
        OffsetDateTime reqOut = body.get("requestedCheckOutAt") != null ? OffsetDateTime.parse(body.get("requestedCheckOutAt").toString()) : null;
        String reason = body.get("reason") != null ? body.get("reason").toString() : "";
        if (reason.isBlank()) throw new BadRequestException("Correction reason is required.");
        User requester = userRepository.findById(principal.getUserId()).orElse(null);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                correctionService.submitCorrectionRequest(
                        principal.getStaffProfileId(), recordId, requestedStatus, reqIn, reqOut, reason, requester),
                "Correction request submitted"));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyCorrections(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null || principal.getStaffProfileId() == null) {
            throw new BadRequestException("Staff profile required.");
        }
        return ResponseEntity.ok(ApiResponse.success(correctionService.getCorrectionsForStaff(principal.getStaffProfileId())));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAllCorrections(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(correctionService.getAllCorrections(status)));
    }

    @PatchMapping("/{id}/decision")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> decideCorrection(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserPrincipal principal) {
        boolean approve = Boolean.TRUE.equals(body.get("approve"));
        String remarks = body.get("remarks") != null ? body.get("remarks").toString() : "";
        User reviewer = userRepository.findById(principal.getUserId()).orElse(null);
        return ResponseEntity.ok(ApiResponse.success(correctionService.decideCorrection(id, approve, remarks, reviewer), "Correction processed"));
    }
}

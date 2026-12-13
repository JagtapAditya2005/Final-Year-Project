package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AttendanceDtos;
import com.attendance.dto.AttendanceDtos.AttendanceResponseDto;
import com.attendance.dto.AttendanceDtos.VerificationAttemptDto;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.VerificationAttempt;
import com.attendance.repository.VerificationAttemptRepository;
import com.attendance.service.AttendanceProcessingService;
import com.attendance.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports & Analytics", description = "Endpoints for detailed attendance reporting and CSV exports")
public class ReportController {

    private final AttendanceProcessingService attendanceProcessingService;
    private final ReportService reportService;
    private final VerificationAttemptRepository verificationAttemptRepository;

    public ReportController(
            AttendanceProcessingService attendanceProcessingService,
            ReportService reportService,
            VerificationAttemptRepository verificationAttemptRepository) {
        this.attendanceProcessingService = attendanceProcessingService;
        this.reportService = reportService;
        this.verificationAttemptRepository = verificationAttemptRepository;
    }

    @GetMapping("/attendance")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STAFF')")
    @Operation(summary = "Get paginated attendance report with multi-criteria filters")
    public ResponseEntity<ApiResponse<Page<AttendanceResponseDto>>> getAttendanceReport(
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Long staffProfileId,
            @RequestParam(required = false) String staffSearch,
            @RequestParam(required = false) String staffCode,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) AttendanceStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime toTime,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        Long effectiveStaffId = staffProfileId;
        String effectiveStaffSearch = (staffSearch != null && !staffSearch.trim().isEmpty()) ? staffSearch : staffCode;

        // Staff can ONLY view their own records; Admin and Teacher can view all or filter by specific staff ID/code
        if (principal != null && "ROLE_STAFF".equalsIgnoreCase(principal.getRole().name())) {
            effectiveStaffId = attendanceProcessingService.resolveStaffProfileId(principal);
            effectiveStaffSearch = null;
        }

        Pageable pageable = PageRequest.of(page, size);
        Page<AttendanceResponseDto> result = attendanceProcessingService.getAttendanceRecords(
                sessionId, effectiveStaffId, effectiveStaffSearch, department, status, fromTime, toTime, pageable
        );
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @GetMapping("/attendance/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STAFF')")
    @Operation(summary = "Export attendance report to CSV")
    public ResponseEntity<byte[]> exportAttendance(
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Long staffProfileId,
            @RequestParam(required = false) String staffSearch,
            @RequestParam(required = false) String staffCode,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) AttendanceStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime toTime,
            @RequestParam(defaultValue = "csv") String format,
            @AuthenticationPrincipal UserPrincipal principal) throws IOException {

        Long effectiveStaffId = staffProfileId;
        String effectiveStaffSearch = (staffSearch != null && !staffSearch.trim().isEmpty()) ? staffSearch : staffCode;

        // Staff can ONLY export their own records; Admin and Teacher can export all or filtered
        if (principal != null && "ROLE_STAFF".equalsIgnoreCase(principal.getRole().name())) {
            effectiveStaffId = attendanceProcessingService.resolveStaffProfileId(principal);
            effectiveStaffSearch = null;
        }

        byte[] csvData = reportService.generateAttendanceCsv(
                sessionId, effectiveStaffId, effectiveStaffSearch, department, status, fromTime, toTime
        );

        String filename = "attendance_report_" + OffsetDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csvData);
    }

    @GetMapping("/verification-logs")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Get verification attempts and security logs filtered by session (Admin/Teacher)")
    public ResponseEntity<ApiResponse<Page<VerificationAttemptDto>>> getVerificationLogs(
            @RequestParam(required = false) Long sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size);
        Page<VerificationAttempt> attempts = (sessionId != null)
                ? verificationAttemptRepository.findBySessionIdOrderByAttemptedAtDesc(sessionId, pageable)
                : verificationAttemptRepository.findAllByOrderByAttemptedAtDesc(pageable);

        Page<VerificationAttemptDto> dtos = attempts.map(attempt -> {
            VerificationAttemptDto dto = new VerificationAttemptDto();
            dto.setId(attempt.getId());
            if (attempt.getSession() != null) {
                dto.setSessionId(attempt.getSession().getId());
                dto.setSessionName(attempt.getSession().getName());
            }
            if (attempt.getStaffProfile() != null) {
                dto.setStaffProfileId(attempt.getStaffProfile().getId());
                dto.setStaffCode(attempt.getStaffProfile().getStaffCode());
                dto.setStaffName(attempt.getStaffProfile().getFullName());
                dto.setDepartment(attempt.getStaffProfile().getDepartment());
            }
            dto.setAttemptedAt(attempt.getAttemptedAt());
            dto.setSuccess(attempt.isSuccess());
            dto.setFailureReason(attempt.getFailureReason());
            dto.setDistanceMeters(attempt.getDistanceMeters());
            dto.setConfidenceScore(attempt.getConfidenceScore());
            dto.setIpAddress(attempt.getIpAddress());
            return dto;
        });

        return ResponseEntity.ok(ApiResponse.success(dtos));
    }
}

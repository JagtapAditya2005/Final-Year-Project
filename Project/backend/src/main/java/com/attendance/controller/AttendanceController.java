package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AttendanceDtos.*;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.User;
import com.attendance.repository.UserRepository;
import com.attendance.service.AttendanceProcessingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1/attendance")
@Tag(name = "Attendance Processing", description = "Endpoints for marking attendance, querying attendance logs, and manual corrections")
public class AttendanceController {

    private final AttendanceProcessingService attendanceProcessingService;
    private final UserRepository userRepository;

    public AttendanceController(AttendanceProcessingService attendanceProcessingService, UserRepository userRepository) {
        this.attendanceProcessingService = attendanceProcessingService;
        this.userRepository = userRepository;
    }

    @PostMapping("/mark")
    @PreAuthorize("hasAnyRole('STAFF', 'TEACHER', 'ADMIN')")
    @Operation(summary = "Mark attendance by submitting face biometric capture and GPS coordinates")
    public ResponseEntity<ApiResponse<AttendanceResponseDto>> markAttendance(
            @Valid @RequestBody MarkAttendanceRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest) {

        String clientIp = extractClientIp(servletRequest);
        AttendanceResponseDto response = attendanceProcessingService.markAttendance(request, principal, clientIp);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Attendance verified and recorded successfully"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STAFF')")
    @Operation(summary = "Query attendance records with filters (session, staff, staffCode/search, department, status, date)")
    public ResponseEntity<ApiResponse<Page<AttendanceResponseDto>>> getAttendance(
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Long staffProfileId,
            @RequestParam(required = false) String staffSearch,
            @RequestParam(required = false) String staffCode,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) AttendanceStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime toTime,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        Long effectiveStaffId = staffProfileId;
        String effectiveStaffSearch = (staffSearch != null && !staffSearch.trim().isEmpty()) ? staffSearch : staffCode;

        // If regular staff, restrict query strictly to their own staff profile (Admin and Teacher can see all)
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

    @GetMapping("/{attendanceId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STAFF')")
    @Operation(summary = "Get single attendance record details by ID")
    public ResponseEntity<ApiResponse<AttendanceResponseDto>> getAttendanceById(
            @PathVariable Long attendanceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        AttendanceResponseDto record = attendanceProcessingService.getAttendanceById(attendanceId);

        // If regular staff, verify this record belongs to them
        if (principal != null && "ROLE_STAFF".equalsIgnoreCase(principal.getRole().name())) {
            Long myStaffId = attendanceProcessingService.resolveStaffProfileId(principal);
            if (myStaffId == null || !myStaffId.equals(record.getStaffProfileId())) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Access denied: You can only view your own attendance records."
                );
            }
        }

        return ResponseEntity.ok(ApiResponse.success(record));
    }

    @PatchMapping("/{attendanceId}/correct")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Manually correct attendance status with reason and audit trail (Admin/Teacher only)")
    public ResponseEntity<ApiResponse<AttendanceResponseDto>> correctAttendance(
            @PathVariable Long attendanceId,
            @Valid @RequestBody ManualCorrectionRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        User user = userRepository.findById(principal.getUserId()).orElse(null);
        AttendanceResponseDto updated = attendanceProcessingService.correctAttendance(attendanceId, request, user);
        return ResponseEntity.ok(ApiResponse.success(updated, "Attendance status manually updated"));
    }

    private String extractClientIp(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isEmpty()) {
            return xf.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

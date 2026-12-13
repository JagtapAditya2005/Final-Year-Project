package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.SessionDtos.CreateSessionRequest;
import com.attendance.dto.SessionDtos.SessionResponseDto;
import com.attendance.entity.User;
import com.attendance.repository.UserRepository;
import com.attendance.service.AttendanceSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/attendance-sessions")
@Tag(name = "Attendance Sessions", description = "Endpoints for creating, managing, and querying attendance sessions")
public class AttendanceSessionController {

    private final AttendanceSessionService sessionService;
    private final UserRepository userRepository;

    public AttendanceSessionController(AttendanceSessionService sessionService, UserRepository userRepository) {
        this.sessionService = sessionService;
        this.userRepository = userRepository;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Create a new attendance geofenced session (Admin/Teacher only)")
    public ResponseEntity<ApiResponse<SessionResponseDto>> createSession(
            @Valid @RequestBody CreateSessionRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        User user = userRepository.findById(principal.getUserId()).orElse(null);
        SessionResponseDto created = sessionService.createSession(request, user);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(created, "Attendance session created successfully"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "List all attendance sessions with pagination")
    public ResponseEntity<ApiResponse<Page<SessionResponseDto>>> getAllSessions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<SessionResponseDto> sessions = sessionService.getAllSessions(pageable);
        return ResponseEntity.ok(ApiResponse.success(sessions));
    }

    @GetMapping("/active")
    @Operation(summary = "Get list of currently open and active attendance sessions available to the authenticated user")
    public ResponseEntity<ApiResponse<List<SessionResponseDto>>> getActiveSessions(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<SessionResponseDto> activeSessions = sessionService.getActiveSessionsForUser(principal);
        return ResponseEntity.ok(ApiResponse.success(activeSessions));
    }

    @GetMapping("/departments")
    @Operation(summary = "Get list of all distinct departments registered in the system")
    public ResponseEntity<ApiResponse<List<String>>> getDepartments() {
        List<String> departments = sessionService.getDistinctDepartments();
        return ResponseEntity.ok(ApiResponse.success(departments));
    }

    @GetMapping("/{sessionId}")
    @Operation(summary = "Get attendance session details by ID")
    public ResponseEntity<ApiResponse<SessionResponseDto>> getSessionById(@PathVariable Long sessionId) {
        SessionResponseDto session = sessionService.getSessionById(sessionId);
        return ResponseEntity.ok(ApiResponse.success(session));
    }

    @PatchMapping("/{sessionId}/close")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Manually close an active attendance session (Admin/Teacher only)")
    public ResponseEntity<ApiResponse<SessionResponseDto>> closeSession(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        User user = userRepository.findById(principal.getUserId()).orElse(null);
        SessionResponseDto closed = sessionService.closeSession(sessionId, user);
        return ResponseEntity.ok(ApiResponse.success(closed, "Attendance session closed successfully"));
    }
}

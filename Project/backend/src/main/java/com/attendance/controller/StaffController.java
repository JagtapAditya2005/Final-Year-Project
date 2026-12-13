package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.BiometricDtos.BiometricEnrollmentRequest;
import com.attendance.dto.BiometricDtos.BiometricStatusDto;
import com.attendance.dto.StaffDtos.*;
import com.attendance.exception.BadRequestException;
import com.attendance.repository.UserRepository;
import com.attendance.service.StaffService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/staff")
@Tag(name = "Staff Management", description = "Endpoints for managing staff profiles and biometric enrollment")
public class StaffController {

    private static final Set<String> ALLOWED_SORTS = Set.of(
            "id", "staffCode", "firstName", "lastName", "email", "department", "designation", "active", "createdAt"
    );

    private final StaffService staffService;
    private final UserRepository userRepository;

    public StaffController(StaffService staffService, UserRepository userRepository) {
        this.staffService = staffService;
        this.userRepository = userRepository;
    }

    @GetMapping("/next-code")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Suggest the next available unique staff code (Admin only)")
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> getNextStaffCode() {
        String code = staffService.getNextAvailableStaffCode();
        return ResponseEntity.ok(ApiResponse.success(java.util.Map.of("suggestedCode", code)));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register new staff member and create associated user account (Admin only)")
    public ResponseEntity<ApiResponse<StaffResponseDto>> createStaff(@Valid @RequestBody CreateStaffRequest request) {
        StaffResponseDto created = staffService.createStaff(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(created, "Staff member created successfully"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "List staff profiles with optional search, department filter, and pagination")
    public ResponseEntity<ApiResponse<Page<StaffResponseDto>>> getStaff(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(defaultValue = "id,desc") String sort) {

        String[] sortParts = sort.split(",");
        String sortProp = ALLOWED_SORTS.contains(sortParts[0]) ? sortParts[0] : "id";
        Sort.Direction direction = (sortParts.length > 1 && "asc".equalsIgnoreCase(sortParts[1]))
                ? Sort.Direction.ASC : Sort.Direction.DESC;

        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, sortProp));
        Page<StaffResponseDto> staffPage = staffService.getStaff(search, department, active, pageable);
        return ResponseEntity.ok(ApiResponse.success(staffPage));
    }

    @GetMapping("/{staffId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Get single staff profile by ID")
    public ResponseEntity<ApiResponse<StaffResponseDto>> getStaffById(@PathVariable Long staffId) {
        StaffResponseDto dto = staffService.getStaffById(staffId);
        return ResponseEntity.ok(ApiResponse.success(dto));
    }

    @PutMapping("/{staffId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update staff profile details (Admin only)")
    public ResponseEntity<ApiResponse<StaffResponseDto>> updateStaff(
            @PathVariable Long staffId,
            @Valid @RequestBody UpdateStaffRequest request) {
        StaffResponseDto updated = staffService.updateStaff(staffId, request);
        return ResponseEntity.ok(ApiResponse.success(updated, "Staff profile updated successfully"));
    }

    @PatchMapping("/{staffId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate or deactivate staff account (Admin only)")
    public ResponseEntity<ApiResponse<StaffResponseDto>> updateStaffStatus(
            @PathVariable Long staffId,
            @RequestBody StaffStatusRequest request) {
        StaffResponseDto updated = staffService.updateStaffStatus(staffId, request.isActive());
        return ResponseEntity.ok(ApiResponse.success(updated, "Staff status updated successfully"));
    }

    @PostMapping("/{staffId}/biometric-enrollment")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register or update biometric enrollment status for staff (Admin only)")
    public ResponseEntity<ApiResponse<BiometricStatusDto>> updateBiometricEnrollment(
            @PathVariable Long staffId,
            @Valid @RequestBody BiometricEnrollmentRequest request) {
        BiometricStatusDto status = staffService.updateBiometricEnrollment(staffId, request);
        return ResponseEntity.ok(ApiResponse.success(status, "Biometric enrollment updated successfully"));
    }

    @PostMapping("/{staffId}/enroll-biometric")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Enroll face photos for a staff member and retrain recognition model (Admin only)")
    public ResponseEntity<ApiResponse<BiometricStatusDto>> enrollBiometricFace(
            @PathVariable Long staffId,
            @RequestBody EnrollFaceRequest request) {
        BiometricStatusDto status = staffService.enrollBiometricFace(
                staffId, request.getFaceImages(), request.isConsentGiven(), request.getConsentVersion());
        return ResponseEntity.ok(ApiResponse.success(status, "Face templates enrolled and model retrained successfully"));
    }

    @DeleteMapping("/{staffId}/biometric")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete biometric templates for a staff member (Admin only)")
    public ResponseEntity<ApiResponse<BiometricStatusDto>> deleteBiometricEnrollment(
            @PathVariable Long staffId,
            @AuthenticationPrincipal UserPrincipal principal) {
        var actor = principal != null ? userRepository.findById(principal.getUserId()).orElse(null) : null;
        BiometricStatusDto status = staffService.deleteBiometricEnrollment(staffId, actor);
        return ResponseEntity.ok(ApiResponse.success(status, "Biometric templates securely deleted"));
    }

    @GetMapping("/me/biometric-status")
    @PreAuthorize("hasAnyRole('STAFF', 'TEACHER', 'ADMIN')")
    @Operation(summary = "Get current user's biometric enrollment status")
    public ResponseEntity<ApiResponse<BiometricStatusDto>> getMyBiometricStatus(
            @AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null || principal.getStaffProfileId() == null) {
            throw new BadRequestException("No staff profile linked to current account.");
        }
        return ResponseEntity.ok(ApiResponse.success(staffService.getBiometricStatus(principal.getStaffProfileId())));
    }

    @PostMapping("/me/enroll-biometric")
    @PreAuthorize("hasAnyRole('STAFF', 'TEACHER', 'ADMIN')")
    @Operation(summary = "Self-service biometric re-enrollment with explicit consent")
    public ResponseEntity<ApiResponse<BiometricStatusDto>> enrollMyBiometricFace(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody EnrollFaceRequest request) {
        if (principal == null || principal.getStaffProfileId() == null) {
            throw new BadRequestException("No staff profile linked to current account.");
        }
        BiometricStatusDto status = staffService.enrollBiometricFace(
                principal.getStaffProfileId(), request.getFaceImages(), request.isConsentGiven(), request.getConsentVersion());
        return ResponseEntity.ok(ApiResponse.success(status, "Biometric re-enrollment completed"));
    }

    @GetMapping("/{staffId}/biometric-status")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Get biometric enrollment status for a staff member")
    public ResponseEntity<ApiResponse<BiometricStatusDto>> getBiometricStatus(@PathVariable Long staffId) {
        BiometricStatusDto status = staffService.getBiometricStatus(staffId);
        return ResponseEntity.ok(ApiResponse.success(status));
    }
}

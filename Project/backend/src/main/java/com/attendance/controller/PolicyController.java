package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.entity.AttendancePolicy;
import com.attendance.entity.User;
import com.attendance.repository.UserRepository;
import com.attendance.service.AttendancePolicyService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/policies")
@Tag(name = "Attendance Policies", description = "Institutional shift, geofence, biometric & salary deduction rules")
public class PolicyController {
    private final AttendancePolicyService policyService;
    private final UserRepository userRepository;

    public PolicyController(AttendancePolicyService policyService, UserRepository userRepository) {
        this.policyService = policyService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<AttendancePolicy>> getActivePolicy() {
        return ResponseEntity.ok(ApiResponse.success(policyService.getActivePolicy()));
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<AttendancePolicy>> updatePolicy(
            @RequestBody AttendancePolicy incoming,
            @AuthenticationPrincipal UserPrincipal principal) {
        User actor = principal != null ? userRepository.findById(principal.getUserId()).orElse(null) : null;
        return ResponseEntity.ok(ApiResponse.success(policyService.updatePolicy(incoming, actor), "Policy updated"));
    }
}

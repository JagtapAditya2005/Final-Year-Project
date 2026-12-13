package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.entity.User;
import com.attendance.exception.BadRequestException;
import com.attendance.repository.UserRepository;
import com.attendance.service.SalaryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary")
@Tag(name = "Salary & Deductions", description = "Salary structure configuration and policy-driven monthly deduction calculation")
public class SalaryController {
    private final SalaryService salaryService;
    private final UserRepository userRepository;

    public SalaryController(SalaryService salaryService, UserRepository userRepository) {
        this.salaryService = salaryService;
        this.userRepository = userRepository;
    }

    @GetMapping("/structures")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getStructures() {
        return ResponseEntity.ok(ApiResponse.success(salaryService.getAllSalaryStructures()));
    }

    @PutMapping("/structures/{staffId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateStructure(
            @PathVariable Long staffId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserPrincipal principal) {
        BigDecimal basic = new BigDecimal(body.get("monthlyBasicSalary").toString());
        BigDecimal allow = body.get("allowances") != null ? new BigDecimal(body.get("allowances").toString()) : BigDecimal.ZERO;
        LocalDate eff = body.get("effectiveFrom") != null ? LocalDate.parse(body.get("effectiveFrom").toString()) : LocalDate.now();
        User actor = userRepository.findById(principal.getUserId()).orElse(null);
        return ResponseEntity.ok(ApiResponse.success(salaryService.upsertSalaryStructure(staffId, basic, allow, eff, actor), "Salary structure saved"));
    }

    @PostMapping("/calculate")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> calculateMonthly(
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) Long staffId,
            @AuthenticationPrincipal UserPrincipal principal) {
        User actor = userRepository.findById(principal.getUserId()).orElse(null);
        return ResponseEntity.ok(ApiResponse.success(
                salaryService.calculateMonthlyDeductions(year, month, staffId, actor),
                "Monthly salary deductions calculated"));
    }

    @GetMapping("/deductions")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getDeductions(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        LocalDate now = LocalDate.now();
        int y = year != null ? year : now.getYear();
        int m = month != null ? month : now.getMonthValue();
        return ResponseEntity.ok(ApiResponse.success(salaryService.getDeductionsForPeriod(y, m)));
    }

    @GetMapping("/deductions/me")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyDeductions(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null || principal.getStaffProfileId() == null) {
            throw new BadRequestException("Staff profile required.");
        }
        return ResponseEntity.ok(ApiResponse.success(salaryService.getDeductionsForStaff(principal.getStaffProfileId())));
    }
}

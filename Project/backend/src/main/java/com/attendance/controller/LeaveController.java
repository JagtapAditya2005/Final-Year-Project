package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.entity.Holiday;
import com.attendance.entity.LeaveType;
import com.attendance.entity.User;
import com.attendance.exception.BadRequestException;
import com.attendance.repository.UserRepository;
import com.attendance.service.LeaveService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Leave, On-Duty & Holidays", description = "Leave balances, applications, approvals, on-duty, and holiday calendar")
public class LeaveController {
    private final LeaveService leaveService;
    private final UserRepository userRepository;

    public LeaveController(LeaveService leaveService, UserRepository userRepository) {
        this.leaveService = leaveService;
        this.userRepository = userRepository;
    }

    @GetMapping("/leaves/types")
    public ResponseEntity<ApiResponse<List<LeaveType>>> getLeaveTypes() {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getActiveLeaveTypes()));
    }

    @GetMapping("/leaves/balances/me")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyBalances(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Integer year) {
        Long staffId = requireStaffProfile(principal);
        return ResponseEntity.ok(ApiResponse.success(leaveService.getBalancesForStaff(staffId, year)));
    }

    @GetMapping("/leaves/balances/{staffId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getStaffBalances(
            @PathVariable Long staffId,
            @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getBalancesForStaff(staffId, year)));
    }

    @PostMapping("/leaves")
    public ResponseEntity<ApiResponse<Map<String, Object>>> applyLeave(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, Object> body) {
        Long staffId = requireStaffProfile(principal);
        String code = body.get("leaveTypeCode") != null ? body.get("leaveTypeCode").toString() : "CL";
        LocalDate start = LocalDate.parse(body.get("startDate").toString());
        LocalDate end = body.get("endDate") != null ? LocalDate.parse(body.get("endDate").toString()) : start;
        boolean halfDay = Boolean.TRUE.equals(body.get("halfDay"));
        String session = body.get("halfDaySession") != null ? body.get("halfDaySession").toString() : null;
        String reason = body.get("reason") != null ? body.get("reason").toString() : "";
        if (reason.isBlank()) throw new BadRequestException("Reason is required.");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(leaveService.applyLeave(staffId, code, start, end, halfDay, session, reason), "Leave request submitted"));
    }

    @GetMapping("/leaves/me")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyLeaves(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getLeavesForStaff(requireStaffProfile(principal))));
    }

    @GetMapping("/leaves")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAllLeaves(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getAllLeaves(status)));
    }

    @PatchMapping("/leaves/{id}/decision")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> decideLeave(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserPrincipal principal) {
        boolean approve = Boolean.TRUE.equals(body.get("approve"));
        String remarks = body.get("remarks") != null ? body.get("remarks").toString() : "";
        User reviewer = userRepository.findById(principal.getUserId()).orElse(null);
        return ResponseEntity.ok(ApiResponse.success(leaveService.decideLeave(id, approve, remarks, reviewer), "Leave decision saved"));
    }

    @PostMapping("/on-duty")
    public ResponseEntity<ApiResponse<Map<String, Object>>> applyOnDuty(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, Object> body) {
        Long staffId = requireStaffProfile(principal);
        LocalDate dutyDate = LocalDate.parse(body.get("dutyDate").toString());
        LocalDate endDate = body.get("endDate") != null ? LocalDate.parse(body.get("endDate").toString()) : dutyDate;
        String purpose = body.get("purpose") != null ? body.get("purpose").toString() : "";
        if (purpose.isBlank()) throw new BadRequestException("Purpose is required.");
        String loc = body.get("locationName") != null ? body.get("locationName").toString() : null;
        String remarks = body.get("remarks") != null ? body.get("remarks").toString() : null;
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(leaveService.applyOnDuty(staffId, dutyDate, endDate, purpose, loc, remarks), "On-duty submitted"));
    }

    @GetMapping("/on-duty/me")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyOnDuty(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getOnDutyForStaff(requireStaffProfile(principal))));
    }

    @GetMapping("/on-duty")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAllOnDuty(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getAllOnDuty(status)));
    }

    @PatchMapping("/on-duty/{id}/decision")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> decideOnDuty(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserPrincipal principal) {
        boolean approve = Boolean.TRUE.equals(body.get("approve"));
        String remarks = body.get("remarks") != null ? body.get("remarks").toString() : "";
        User reviewer = userRepository.findById(principal.getUserId()).orElse(null);
        return ResponseEntity.ok(ApiResponse.success(leaveService.decideOnDuty(id, approve, remarks, reviewer), "On-duty decision saved"));
    }

    @GetMapping("/holidays")
    public ResponseEntity<ApiResponse<List<Holiday>>> getHolidays() {
        return ResponseEntity.ok(ApiResponse.success(leaveService.getHolidays()));
    }

    @PostMapping("/holidays")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Holiday>> addHoliday(@RequestBody Map<String, String> body) {
        LocalDate date = LocalDate.parse(body.get("holidayDate"));
        Holiday h = leaveService.addHoliday(date, body.get("name"), body.get("holidayType"), body.get("description"));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(h, "Holiday added"));
    }

    @DeleteMapping("/holidays/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteHoliday(@PathVariable Long id) {
        leaveService.deleteHoliday(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Holiday removed"));
    }

    private Long requireStaffProfile(UserPrincipal principal) {
        if (principal == null || principal.getStaffProfileId() == null) {
            throw new BadRequestException("Current user does not have an associated staff profile.");
        }
        return principal.getStaffProfileId();
    }
}

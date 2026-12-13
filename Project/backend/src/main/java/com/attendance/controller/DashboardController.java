package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.dto.DashboardDtos.DashboardSummaryDto;
import com.attendance.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.attendance.config.UserPrincipal;
import com.attendance.dto.DashboardDtos.StaffDashboardSummaryDto;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard Analytics", description = "Endpoints for high-level attendance KPIs and metrics")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    @Operation(summary = "Get daily attendance summary, active sessions, and KPI metrics (Admin/Teacher only)")
    public ResponseEntity<ApiResponse<DashboardSummaryDto>> getDashboardSummary() {
        DashboardSummaryDto summary = dashboardService.getSummary();
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    @GetMapping("/staff-summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STAFF')")
    @Operation(summary = "Get personal staff attendance metrics, pie breakdown, and weekly history")
    public ResponseEntity<ApiResponse<StaffDashboardSummaryDto>> getStaffSummary(
            @AuthenticationPrincipal UserPrincipal principal) {
        StaffDashboardSummaryDto summary = dashboardService.getStaffSummary(principal);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }
}

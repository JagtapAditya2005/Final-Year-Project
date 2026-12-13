package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.entity.Department;
import com.attendance.entity.Designation;
import com.attendance.service.OrganizationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Organization", description = "Department and Designation management")
public class OrganizationController {
    private final OrganizationService organizationService;

    public OrganizationController(OrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    @GetMapping("/departments")
    public ResponseEntity<ApiResponse<List<Department>>> getDepartments(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return ResponseEntity.ok(ApiResponse.success(organizationService.getAllDepartments(activeOnly)));
    }

    @PostMapping("/departments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Department>> createDepartment(@RequestBody Map<String, String> body) {
        Department d = organizationService.createDepartment(body.get("code"), body.get("name"), body.get("description"));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(d, "Department created"));
    }

    @PutMapping("/departments/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Department>> updateDepartment(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String name = body.get("name") != null ? body.get("name").toString() : null;
        String desc = body.get("description") != null ? body.get("description").toString() : null;
        Boolean active = body.get("active") instanceof Boolean b ? b : null;
        return ResponseEntity.ok(ApiResponse.success(organizationService.updateDepartment(id, name, desc, active)));
    }

    @GetMapping("/designations")
    public ResponseEntity<ApiResponse<List<Designation>>> getDesignations(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return ResponseEntity.ok(ApiResponse.success(organizationService.getAllDesignations(activeOnly)));
    }

    @PostMapping("/designations")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Designation>> createDesignation(@RequestBody Map<String, String> body) {
        Designation g = organizationService.createDesignation(body.get("code"), body.get("name"), body.get("description"));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(g, "Designation created"));
    }

    @PutMapping("/designations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Designation>> updateDesignation(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String name = body.get("name") != null ? body.get("name").toString() : null;
        String desc = body.get("description") != null ? body.get("description").toString() : null;
        Boolean active = body.get("active") instanceof Boolean b ? b : null;
        return ResponseEntity.ok(ApiResponse.success(organizationService.updateDesignation(id, name, desc, active)));
    }
}

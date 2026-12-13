package com.attendance.secure.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.secure.dto.VerificationDtos.*;
import com.attendance.secure.service.FaceVerificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/sessions")
@Tag(name = "Secure Attendance Verification", description = "Dual-gate Geofence + Multi-Modal Liveness + FaceNet attendance endpoints")
public class SecureSessionController {

    private final FaceVerificationService faceVerificationService;

    public SecureSessionController(FaceVerificationService faceVerificationService) {
        this.faceVerificationService = faceVerificationService;
    }

    @PostMapping("/{id}/verify-location")
    @PreAuthorize("hasAnyRole('STAFF', 'TEACHER', 'ADMIN')")
    @Operation(summary = "Step 1: Verify GPS location inside session geofence and issue single-use locationToken")
    public ResponseEntity<ApiResponse<VerifyLocationResponse>> verifyLocation(
            @PathVariable("id") Long sessionId,
            @Valid @RequestBody VerifyLocationRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest) {

        String clientIp = extractClientIp(servletRequest);
        VerifyLocationResponse response = faceVerificationService.verifyLocation(
                sessionId, request, principal, clientIp);
        return ResponseEntity.ok(ApiResponse.success(response, "Location verified successfully"));
    }

    @PostMapping(value = "/{id}/verify-face", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('STAFF', 'TEACHER', 'ADMIN')")
    @Operation(summary = "Step 2: Passive CNN anti-spoofing + strict 1:1 FaceNet match + attendance check-in/out")
    public ResponseEntity<ApiResponse<SecureVerifyFaceResponse>> verifyFace(
            @PathVariable("id") Long sessionId,
            @RequestParam("locationToken") String locationToken,
            @RequestParam("frames") List<MultipartFile> frames,
            @RequestParam(value = "meta", required = false) String meta,
            @RequestParam(value = "requestType", defaultValue = "CHECK_IN") String requestType,
            @RequestParam(value = "cameraCaptureMs", required = false) Integer cameraCaptureMs,
            @RequestParam(value = "deviceInfo", required = false) String deviceInfo,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest) {

        String clientIp = extractClientIp(servletRequest);
        String resolvedDeviceInfo = deviceInfo != null ? deviceInfo : servletRequest.getHeader("User-Agent");
        SecureVerifyFaceResponse response = faceVerificationService.verifySequenceAndMatch(
                sessionId,
                locationToken,
                frames,
                meta,
                requestType,
                cameraCaptureMs,
                principal,
                resolvedDeviceInfo,
                clientIp
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, response.getMessage()));
    }

    private String extractClientIp(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isEmpty()) {
            return xf.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}


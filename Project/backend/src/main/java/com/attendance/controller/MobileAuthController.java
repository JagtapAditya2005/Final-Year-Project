package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AuthDtos.*;
import com.attendance.service.MobileOtpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Mobile OTP Authentication", description = "Mobile OTP password reset and first-time staff verification endpoints")
public class MobileAuthController {

    private final MobileOtpService mobileOtpService;

    public MobileAuthController(MobileOtpService mobileOtpService) {
        this.mobileOtpService = mobileOtpService;
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request a 6-digit Mobile OTP for password reset")
    public ResponseEntity<ApiResponse<MobileOtpDispatchResponse>> forgotPassword(
            @Valid @RequestBody MobileForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        MobileOtpDispatchResponse response = mobileOtpService.requestPasswordResetOtp(
                request.getMobileNumber(), resolveClientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success(response, response.getMessage()));
    }

    @PostMapping("/verify-reset-otp")
    @Operation(summary = "Verify 6-digit Mobile OTP for password reset")
    public ResponseEntity<ApiResponse<Boolean>> verifyResetOtp(
            @Valid @RequestBody MobileVerifyOtpRequest request) {
        boolean valid = mobileOtpService.verifyPasswordResetOtp(request.getMobileNumber(), request.getOtp());
        return ResponseEntity.ok(ApiResponse.success(valid, "OTP verified. You may now reset your password."));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset password using verified Mobile OTP")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @Valid @RequestBody MobileResetPasswordRequest request) {
        mobileOtpService.resetPasswordWithMobileOtp(request);
        return ResponseEntity.ok(ApiResponse.success(null, "Password reset successfully. Please log in with your new password."));
    }

    @PostMapping("/first-login/send-otp")
    @Operation(summary = "Send Mobile OTP for first-time staff account verification")
    public ResponseEntity<ApiResponse<MobileOtpDispatchResponse>> sendFirstLoginOtp(
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest httpRequest) {
        MobileOtpDispatchResponse response = mobileOtpService.sendFirstLoginOtp(
                principal, resolveClientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success(response, response.getMessage()));
    }

    @PostMapping("/first-login/verify-otp")
    @Operation(summary = "Verify Mobile OTP for first-time staff account")
    public ResponseEntity<ApiResponse<UserDto>> verifyFirstLoginOtp(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody FirstLoginVerifyOtpRequest request) {
        UserDto updatedUser = mobileOtpService.verifyFirstLoginOtp(principal, request.getOtp());
        return ResponseEntity.ok(ApiResponse.success(updatedUser, "Mobile number verified. Please change your temporary password."));
    }

    @PostMapping("/first-login/change-password")
    @Operation(summary = "Change temporary password after first-time mobile OTP verification")
    public ResponseEntity<ApiResponse<LoginResponse>> changeFirstLoginPassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody FirstLoginChangePasswordRequest request) {
        LoginResponse response = mobileOtpService.completeFirstLoginPasswordChange(principal, request);
        return ResponseEntity.ok(ApiResponse.success(response, "Account verified and password updated successfully."));
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

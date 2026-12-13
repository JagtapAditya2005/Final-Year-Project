package com.attendance.controller;

import com.attendance.common.ApiResponse;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AuthDtos.*;
import com.attendance.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "User authentication and session verification endpoints")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate user and issue JWT access token")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Login successful"));
    }

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user profile and roles")
    public ResponseEntity<ApiResponse<UserDto>> getCurrentUser(@AuthenticationPrincipal UserPrincipal principal) {
        UserDto userDto = authService.getCurrentUser(principal);
        return ResponseEntity.ok(ApiResponse.success(userDto));
    }

    @PostMapping("/forgot-password/send-otp")
    @Operation(summary = "Generate and send OTP to user's registered email for password reset")
    public ResponseEntity<ApiResponse<ForgotPasswordResponse>> sendPasswordResetOtp(
            @Valid @RequestBody ForgotPasswordRequest request) {
        ForgotPasswordResponse response = authService.sendPasswordResetOtp(request);
        return ResponseEntity.ok(ApiResponse.success(response, response.getMessage()));
    }

    @PostMapping("/forgot-password/verify-otp")
    @Operation(summary = "Validate OTP code prior to resetting password")
    public ResponseEntity<ApiResponse<Boolean>> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request) {
        boolean valid = authService.verifyOtp(request);
        return ResponseEntity.ok(ApiResponse.success(valid, "OTP is valid"));
    }

    @PostMapping("/forgot-password/reset")
    @Operation(summary = "Reset account password using verified OTP code")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.success(null, "Password has been successfully reset. Please log in with your new credentials."));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change password for currently authenticated user")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(principal, request);
        return ResponseEntity.ok(ApiResponse.success(null, "Password changed successfully."));
    }

    @PostMapping("/change-username")
    @Operation(summary = "Update username for currently authenticated user and refresh JWT")
    public ResponseEntity<ApiResponse<LoginResponse>> changeUsername(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangeUsernameRequest request) {
        LoginResponse response = authService.changeUsername(principal, request);
        return ResponseEntity.ok(ApiResponse.success(response, "Username updated successfully."));
    }
}

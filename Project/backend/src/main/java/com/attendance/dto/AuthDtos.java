package com.attendance.dto;

import com.attendance.entity.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class AuthDtos {

    public static class LoginRequest {
        @NotBlank(message = "Username or email is required")
        private String username;

        @NotBlank(message = "Password is required")
        private String password;

        public LoginRequest() {}

        public LoginRequest(String username, String password) {
            this.username = username;
            this.password = password;
        }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }

    public static class LoginResponse {
        private String token;
        private String tokenType = "Bearer";
        private long expiresIn;
        private UserDto user;

        public LoginResponse() {}

        public LoginResponse(String token, long expiresIn, UserDto user) {
            this.token = token;
            this.tokenType = "Bearer";
            this.expiresIn = expiresIn;
            this.user = user;
        }

        public String getToken() { return token; }
        public void setToken(String token) { this.token = token; }

        public String getTokenType() { return tokenType; }
        public void setTokenType(String tokenType) { this.tokenType = tokenType; }

        public long getExpiresIn() { return expiresIn; }
        public void setExpiresIn(long expiresIn) { this.expiresIn = expiresIn; }

        public UserDto getUser() { return user; }
        public void setUser(UserDto user) { this.user = user; }
    }

    public static class UserDto {
        private Long id;
        private String username;
        private String email;
        private String mobileNumber;
        private Role role;
        private Long staffProfileId;
        private String staffCode;
        private String fullName;
        private boolean mobileVerified = true;
        private boolean mustChangePassword = false;

        public UserDto() {}

        public UserDto(Long id, String username, String email, Role role, Long staffProfileId, String staffCode, String fullName) {
            this(id, username, email, null, role, staffProfileId, staffCode, fullName);
        }

        public UserDto(Long id, String username, String email, String mobileNumber, Role role, Long staffProfileId, String staffCode, String fullName) {
            this.id = id;
            this.username = username;
            this.email = email;
            this.mobileNumber = mobileNumber;
            this.role = role;
            this.staffProfileId = staffProfileId;
            this.staffCode = staffCode;
            this.fullName = fullName;
        }

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }

        public Role getRole() { return role; }
        public void setRole(Role role) { this.role = role; }

        public Long getStaffProfileId() { return staffProfileId; }
        public void setStaffProfileId(Long staffProfileId) { this.staffProfileId = staffProfileId; }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }

        public boolean isMobileVerified() { return mobileVerified; }
        public void setMobileVerified(boolean mobileVerified) { this.mobileVerified = mobileVerified; }

        public boolean isMustChangePassword() { return mustChangePassword; }
        public void setMustChangePassword(boolean mustChangePassword) { this.mustChangePassword = mustChangePassword; }
    }

    public static class ForgotPasswordRequest {
        @NotBlank(message = "Email or username is required")
        private String identifier;

        public ForgotPasswordRequest() {}

        public ForgotPasswordRequest(String identifier) {
            this.identifier = identifier;
        }

        public String getIdentifier() { return identifier; }
        public void setIdentifier(String identifier) { this.identifier = identifier; }
    }

    public static class ForgotPasswordResponse {
        private String email;
        private String maskedEmail;
        private String message;
        private boolean emailSent;

        public ForgotPasswordResponse() {}

        public ForgotPasswordResponse(String email, String maskedEmail, String message, boolean emailSent) {
            this.email = email;
            this.maskedEmail = maskedEmail;
            this.message = message;
            this.emailSent = emailSent;
        }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getMaskedEmail() { return maskedEmail; }
        public void setMaskedEmail(String maskedEmail) { this.maskedEmail = maskedEmail; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }

        public boolean isEmailSent() { return emailSent; }
        public void setEmailSent(boolean emailSent) { this.emailSent = emailSent; }
    }

    public static class VerifyOtpRequest {
        @NotBlank(message = "Email is required")
        private String email;

        @NotBlank(message = "OTP code is required")
        private String otp;

        public VerifyOtpRequest() {}

        public VerifyOtpRequest(String email, String otp) {
            this.email = email;
            this.otp = otp;
        }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getOtp() { return otp; }
        public void setOtp(String otp) { this.otp = otp; }
    }

    public static class ResetPasswordRequest {
        @NotBlank(message = "Email is required")
        private String email;

        @NotBlank(message = "OTP code is required")
        private String otp;

        @NotBlank(message = "New password is required")
        @Size(min = 6, message = "Password must be at least 6 characters")
        private String newPassword;

        public ResetPasswordRequest() {}

        public ResetPasswordRequest(String email, String otp, String newPassword) {
            this.email = email;
            this.otp = otp;
            this.newPassword = newPassword;
        }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getOtp() { return otp; }
        public void setOtp(String otp) { this.otp = otp; }

        public String getNewPassword() { return newPassword; }
        public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
    }

    public static class ChangePasswordRequest {
        @NotBlank(message = "Current password is required")
        private String currentPassword;

        @NotBlank(message = "New password is required")
        @Size(min = 6, message = "Password must be at least 6 characters")
        private String newPassword;

        public ChangePasswordRequest() {}

        public ChangePasswordRequest(String currentPassword, String newPassword) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }

        public String getCurrentPassword() { return currentPassword; }
        public void setCurrentPassword(String currentPassword) { this.currentPassword = currentPassword; }

        public String getNewPassword() { return newPassword; }
        public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
    }

    public static class ChangeUsernameRequest {
        @NotBlank(message = "New username is required")
        @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
        @jakarta.validation.constraints.Pattern(
                regexp = "^[A-Za-z0-9_.-]+$",
                message = "Username may only contain letters, numbers, underscores, dots, or hyphens"
        )
        private String newUsername;

        public ChangeUsernameRequest() {}

        public ChangeUsernameRequest(String newUsername) {
            this.newUsername = newUsername;
        }

        public String getNewUsername() { return newUsername; }
        public void setNewUsername(String newUsername) { this.newUsername = newUsername; }
    }

    public static class MobileForgotPasswordRequest {
        @NotBlank(message = "Mobile number is required")
        @jakarta.validation.constraints.Pattern(
                regexp = "^[+]?[0-9\\s\\-()]{10,16}$",
                message = "Enter a valid registered mobile number"
        )
        private String mobileNumber;

        public MobileForgotPasswordRequest() {}
        public MobileForgotPasswordRequest(String mobileNumber) { this.mobileNumber = mobileNumber; }
        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }
    }

    public static class MobileVerifyOtpRequest {
        @NotBlank(message = "Mobile number is required")
        private String mobileNumber;

        @NotBlank(message = "6-digit OTP is required")
        @jakarta.validation.constraints.Pattern(regexp = "^[0-9]{6}$", message = "OTP must be exactly 6 digits")
        private String otp;

        public MobileVerifyOtpRequest() {}
        public MobileVerifyOtpRequest(String mobileNumber, String otp) {
            this.mobileNumber = mobileNumber;
            this.otp = otp;
        }
        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }
        public String getOtp() { return otp; }
        public void setOtp(String otp) { this.otp = otp; }
    }

    public static class MobileResetPasswordRequest {
        @NotBlank(message = "Mobile number is required")
        private String mobileNumber;

        @NotBlank(message = "6-digit OTP is required")
        @jakarta.validation.constraints.Pattern(regexp = "^[0-9]{6}$", message = "OTP must be exactly 6 digits")
        private String otp;

        @NotBlank(message = "New password is required")
        @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
        private String newPassword;

        @NotBlank(message = "Confirm password is required")
        private String confirmPassword;

        public MobileResetPasswordRequest() {}
        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }
        public String getOtp() { return otp; }
        public void setOtp(String otp) { this.otp = otp; }
        public String getNewPassword() { return newPassword; }
        public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
        public String getConfirmPassword() { return confirmPassword; }
        public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
    }

    public static class FirstLoginVerifyOtpRequest {
        @NotBlank(message = "6-digit OTP is required")
        @jakarta.validation.constraints.Pattern(regexp = "^[0-9]{6}$", message = "OTP must be exactly 6 digits")
        private String otp;

        public FirstLoginVerifyOtpRequest() {}
        public FirstLoginVerifyOtpRequest(String otp) { this.otp = otp; }
        public String getOtp() { return otp; }
        public void setOtp(String otp) { this.otp = otp; }
    }

    public static class FirstLoginChangePasswordRequest {
        @NotBlank(message = "New password is required")
        @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
        private String newPassword;

        @NotBlank(message = "Confirm password is required")
        private String confirmPassword;

        public FirstLoginChangePasswordRequest() {}
        public String getNewPassword() { return newPassword; }
        public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
        public String getConfirmPassword() { return confirmPassword; }
        public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
    }

    public static class MobileOtpDispatchResponse {
        private String maskedMobile;
        private String message;
        private int expiresInSeconds;
        private int resendCooldownSeconds;
        private boolean smsDelivered;

        public MobileOtpDispatchResponse() {}
        public MobileOtpDispatchResponse(String maskedMobile, String message, int expiresInSeconds, int resendCooldownSeconds, boolean smsDelivered) {
            this.maskedMobile = maskedMobile;
            this.message = message;
            this.expiresInSeconds = expiresInSeconds;
            this.resendCooldownSeconds = resendCooldownSeconds;
            this.smsDelivered = smsDelivered;
        }
        public String getMaskedMobile() { return maskedMobile; }
        public String getMessage() { return message; }
        public int getExpiresInSeconds() { return expiresInSeconds; }
        public int getResendCooldownSeconds() { return resendCooldownSeconds; }
        public boolean isSmsDelivered() { return smsDelivered; }
    }
}

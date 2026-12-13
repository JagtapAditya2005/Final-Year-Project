package com.attendance.service;

import com.attendance.config.JwtTokenProvider;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AuthDtos.*;
import com.attendance.entity.PasswordResetOtp;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.User;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.PasswordResetOtpRepository;
import com.attendance.repository.StaffProfileRepository;
import com.attendance.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.List;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;
    private final UserRepository userRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final PasswordResetOtpRepository passwordResetOtpRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final long expirationMs;
    private final String customAdminEmail;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            AuthenticationManager authenticationManager,
            JwtTokenProvider tokenProvider,
            UserRepository userRepository,
            StaffProfileRepository staffProfileRepository,
            PasswordResetOtpRepository passwordResetOtpRepository,
            EmailService emailService,
            PasswordEncoder passwordEncoder,
            @Value("${app.jwt.expiration-ms:86400000}") long expirationMs,
            @Value("${app.admin.email:${ADMIN_EMAIL:}}") String customAdminEmail) {
        this.authenticationManager = authenticationManager;
        this.tokenProvider = tokenProvider;
        this.userRepository = userRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.passwordResetOtpRepository = passwordResetOtpRepository;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
        this.expirationMs = expirationMs;
        this.customAdminEmail = customAdminEmail;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword())
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();

        String token = tokenProvider.generateToken(
                authentication,
                principal.getUserId(),
                principal.getStaffProfileId(),
                principal.getStaffCode()
        );

        UserDto userDto = new UserDto(
                principal.getUserId(),
                principal.getUsername(),
                principal.getEmail(),
                principal.getMobileNumber(),
                principal.getRole(),
                principal.getStaffProfileId(),
                principal.getStaffCode(),
                principal.getFullName()
        );
        userDto.setMobileVerified(principal.isMobileVerified());
        userDto.setMustChangePassword(principal.isMustChangePassword());

        return new LoginResponse(token, expirationMs, userDto);
    }

    @Transactional(readOnly = true)
    public UserDto getCurrentUser(UserPrincipal principal) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + principal.getUserId()));

        StaffProfile profile = staffProfileRepository.findByUserId(user.getId()).orElse(null);

        UserDto dto = new UserDto(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getMobileNumber(),
                user.getRole(),
                profile != null ? profile.getId() : null,
                profile != null ? profile.getStaffCode() : null,
                profile != null ? profile.getFullName() : user.getUsername()
        );
        dto.setMobileVerified(user.isMobileVerified());
        dto.setMustChangePassword(user.isMustChangePassword());
        return dto;
    }

    @Transactional
    public ForgotPasswordResponse sendPasswordResetOtp(ForgotPasswordRequest request) {
        String identifier = request.getIdentifier().trim();
        User user = null;
        if (identifier.contains("@")) {
            user = userRepository.findByEmail(identifier.toLowerCase()).orElse(null);
            // If not found by email directly, check if it matches configured ADMIN_EMAIL
            if (user == null && customAdminEmail != null && identifier.equalsIgnoreCase(customAdminEmail.trim())) {
                user = userRepository.findByUsername("admin").orElse(null);
            }
        } else {
            user = userRepository.findByUsername(identifier).orElse(null);
        }

        if (user == null) {
            throw new ResourceNotFoundException("No registered account found for: " + identifier + ". Please verify your email or username.");
        }

        // Invalidate any active, unused OTPs for this email
        List<PasswordResetOtp> existingOtps = passwordResetOtpRepository.findAllByEmailIgnoreCaseAndUsedFalse(user.getEmail());
        for (PasswordResetOtp otp : existingOtps) {
            otp.setUsed(true);
        }
        passwordResetOtpRepository.saveAll(existingOtps);

        // Generate 6-digit numeric OTP
        String otpCode = String.format("%06d", secureRandom.nextInt(1_000_000));
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(10);

        PasswordResetOtp newOtp = new PasswordResetOtp(user.getEmail(), otpCode, expiresAt);
        passwordResetOtpRepository.save(newOtp);

        // Deliver via email service (strictly sends to mailbox, throws exception if delivery fails)
        emailService.sendOtpEmail(user.getEmail(), otpCode);
        String maskedEmail = maskEmail(user.getEmail());

        String message = "A 6-digit verification OTP has been sent to your email mailbox (" + maskedEmail + "). Please check your inbox.";

        return new ForgotPasswordResponse(
                maskedEmail,
                maskedEmail,
                message,
                true
        );
    }

    private void validateOtpAttempt(PasswordResetOtp otp, String submittedOtp) {
        if (otp.getAttemptCount() >= 5) {
            otp.setUsed(true);
            passwordResetOtpRepository.save(otp);
            throw new IllegalArgumentException("Maximum OTP verification attempts exceeded. Please request a new OTP.");
        }
        if (!otp.getOtpCode().equals(submittedOtp)) {
            otp.setAttemptCount(otp.getAttemptCount() + 1);
            otp.setLastAttemptAt(OffsetDateTime.now());
            if (otp.getAttemptCount() >= 5) {
                otp.setUsed(true);
            }
            passwordResetOtpRepository.save(otp);
            throw new IllegalArgumentException("Incorrect OTP code. Please double check and try again.");
        }
    }

    @Transactional
    public boolean verifyOtp(VerifyOtpRequest request) {
        String email = resolveEmailForOtp(request.getEmail());
        PasswordResetOtp otp = passwordResetOtpRepository
                .findTopByEmailIgnoreCaseAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(email, OffsetDateTime.now())
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired OTP code. Please request a new code."));

        validateOtpAttempt(otp, request.getOtp().trim());
        return true;
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String email = resolveEmailForOtp(request.getEmail());
        PasswordResetOtp otp = passwordResetOtpRepository
                .findTopByEmailIgnoreCaseAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(email, OffsetDateTime.now())
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired OTP code. Please request a new code."));

        validateOtpAttempt(otp, request.getOtp().trim());

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("No user found for password reset."));

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword().trim()));
        userRepository.save(user);

        otp.setUsed(true);
        passwordResetOtpRepository.save(otp);
    }

    private String resolveEmailForOtp(String identifierOrEmail) {
        String trimmed = identifierOrEmail != null ? identifierOrEmail.trim() : "";
        if (trimmed.contains("@") && !trimmed.contains("***")) {
            return trimmed.toLowerCase();
        }
        return userRepository.findByUsername(trimmed)
                .map(u -> u.getEmail().toLowerCase())
                .orElse(trimmed.toLowerCase());
    }

    @Transactional
    public void changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + principal.getUserId()));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password does not match.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword().trim()));
        userRepository.save(user);
    }

    @Transactional
    public LoginResponse changeUsername(UserPrincipal principal, ChangeUsernameRequest request) {
        String trimmed = request.getNewUsername() != null ? request.getNewUsername().trim() : "";
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("New username is required.");
        }

        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + principal.getUserId()));

        if (trimmed.equals(user.getUsername())) {
            throw new IllegalArgumentException("New username must be different from your current username.");
        }

        if (userRepository.existsByUsername(trimmed)) {
            throw new com.attendance.exception.ConflictException("Username '" + trimmed + "' is already taken.");
        }

        user.setUsername(trimmed);
        user = userRepository.save(user);

        StaffProfile profile = staffProfileRepository.findByUserId(user.getId()).orElse(null);
        UserPrincipal updatedPrincipal = new UserPrincipal(user, profile);
        Authentication auth = new UsernamePasswordAuthenticationToken(
                updatedPrincipal, null, updatedPrincipal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        String newToken = tokenProvider.generateToken(
                auth,
                updatedPrincipal.getUserId(),
                updatedPrincipal.getStaffProfileId(),
                updatedPrincipal.getStaffCode()
        );

        UserDto userDto = new UserDto(
                updatedPrincipal.getUserId(),
                updatedPrincipal.getUsername(),
                updatedPrincipal.getEmail(),
                updatedPrincipal.getMobileNumber(),
                updatedPrincipal.getRole(),
                updatedPrincipal.getStaffProfileId(),
                updatedPrincipal.getStaffCode(),
                updatedPrincipal.getFullName()
        );
        userDto.setMobileVerified(updatedPrincipal.isMobileVerified());
        userDto.setMustChangePassword(updatedPrincipal.isMustChangePassword());
        return new LoginResponse(newToken, expirationMs, userDto);
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        String[] parts = email.split("@");
        String name = parts[0];
        String domain = parts[1];
        if (name.length() <= 2) {
            return name.charAt(0) + "***@" + domain;
        }
        return name.charAt(0) + "***" + name.charAt(name.length() - 1) + "@" + domain;
    }
}

package com.attendance.service;

import com.attendance.config.JwtTokenProvider;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AuthDtos.*;
import com.attendance.entity.PasswordResetOtp;
import com.attendance.entity.Role;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.User;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.PasswordResetOtpRepository;
import com.attendance.repository.StaffProfileRepository;
import com.attendance.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class MobileOtpService {

    private static final Logger log = LoggerFactory.getLogger(MobileOtpService.class);

    public static final String PURPOSE_PASSWORD_RESET = "PASSWORD_RESET";
    public static final String PURPOSE_FIRST_LOGIN = "FIRST_LOGIN";
    public static final int OTP_VALIDITY_SECONDS = 120;
    public static final int RESEND_COOLDOWN_SECONDS = 30;
    public static final int MAX_ATTEMPTS = 5;

    private static final Pattern PASSWORD_STRENGTH = Pattern.compile(
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,100}$"
    );

    private final UserRepository userRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final PasswordResetOtpRepository otpRepository;
    private final PasswordEncoder passwordEncoder;
    private final SmsService smsService;
    private final OtpRateLimiter rateLimiter;
    private final JwtTokenProvider tokenProvider;
    private final long expirationMs;
    private final SecureRandom secureRandom = new SecureRandom();

    public MobileOtpService(
            UserRepository userRepository,
            StaffProfileRepository staffProfileRepository,
            PasswordResetOtpRepository otpRepository,
            PasswordEncoder passwordEncoder,
            SmsService smsService,
            OtpRateLimiter rateLimiter,
            JwtTokenProvider tokenProvider,
            @Value("${app.jwt.expiration-ms:86400000}") long expirationMs) {
        this.userRepository = userRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.otpRepository = otpRepository;
        this.passwordEncoder = passwordEncoder;
        this.smsService = smsService;
        this.rateLimiter = rateLimiter;
        this.tokenProvider = tokenProvider;
        this.expirationMs = expirationMs;
    }

    @Transactional
    public MobileOtpDispatchResponse requestPasswordResetOtp(String rawMobile, String clientIp) {
        String normalizedMobile = normalizeMobileKey(rawMobile);
        if (normalizedMobile.length() < 10) {
            throw new BadRequestException("Please enter a valid 10-digit mobile number.");
        }

        rateLimiter.checkAndRecord("ip:" + (clientIp != null ? clientIp : "unknown"));
        rateLimiter.checkAndRecord("mobile:" + PURPOSE_PASSWORD_RESET + ":" + normalizedMobile);

        enforceResendCooldown(normalizedMobile, PURPOSE_PASSWORD_RESET);

        Optional<User> userOpt = findEnabledUserByMobile(normalizedMobile);
        boolean smsDelivered = false;

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            invalidateOutstandingOtps(normalizedMobile, PURPOSE_PASSWORD_RESET);

            String otpCode = generateSixDigitOtp();
            PasswordResetOtp otpEntity = new PasswordResetOtp();
            otpEntity.setMobileNumber(normalizedMobile);
            otpEntity.setPurpose(PURPOSE_PASSWORD_RESET);
            otpEntity.setEmail(user.getEmail());
            otpEntity.setOtpCode(null);
            otpEntity.setOtpHash(passwordEncoder.encode(otpCode));
            otpEntity.setExpiresAt(OffsetDateTime.now().plusSeconds(OTP_VALIDITY_SECONDS));
            otpEntity.setUsed(false);
            otpEntity.setAttemptCount(0);
            otpRepository.save(otpEntity);

            smsDelivered = smsService.sendOtpSms(user.getMobileNumber(), otpCode, PURPOSE_PASSWORD_RESET);
        }

        // Generic response prevents mobile-number enumeration
        return new MobileOtpDispatchResponse(
                SmsService.maskMobile(normalizedMobile),
                "If an enabled account is registered with this mobile number, a 6-digit OTP has been sent (valid for 2 minutes).",
                OTP_VALIDITY_SECONDS,
                RESEND_COOLDOWN_SECONDS,
                smsDelivered
        );
    }

    @Transactional(noRollbackFor = BadRequestException.class)
    public boolean verifyPasswordResetOtp(String rawMobile, String submittedOtp) {
        String normalizedMobile = normalizeMobileKey(rawMobile);
        PasswordResetOtp otp = otpRepository
                .findTopByMobileNumberAndPurposeAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        normalizedMobile, PURPOSE_PASSWORD_RESET, OffsetDateTime.now())
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP. Please request a new OTP."));

        verifyOtpCodeAgainstHash(otp, submittedOtp, false);
        return true;
    }

    @Transactional(noRollbackFor = BadRequestException.class)
    public void resetPasswordWithMobileOtp(MobileResetPasswordRequest request) {
        validatePasswordPair(request.getNewPassword(), request.getConfirmPassword());

        String normalizedMobile = normalizeMobileKey(request.getMobileNumber());
        PasswordResetOtp otp = otpRepository
                .findTopByMobileNumberAndPurposeAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        normalizedMobile, PURPOSE_PASSWORD_RESET, OffsetDateTime.now())
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP. Please request a new OTP."));

        verifyOtpCodeAgainstHash(otp, request.getOtp(), true);

        User user = findEnabledUserByMobile(normalizedMobile)
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP. Please request a new OTP."));

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword().trim()));
        user.setMustChangePassword(false);
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);

        invalidateOutstandingOtps(normalizedMobile, PURPOSE_PASSWORD_RESET);
        log.info("Password reset completed via mobile OTP for user id {}", user.getId());
    }

    @Transactional
    public MobileOtpDispatchResponse sendFirstLoginOtp(UserPrincipal principal, String clientIp) {
        User user = loadStaffUserForFirstLogin(principal);
        String normalizedMobile = normalizeMobileKey(user.getMobileNumber());
        if (normalizedMobile.length() < 10) {
            throw new BadRequestException("No valid mobile number is registered on this account. Contact administrator.");
        }
        if (user.isMobileVerified()) {
            throw new BadRequestException("Mobile number is already verified.");
        }

        rateLimiter.checkAndRecord("ip:" + (clientIp != null ? clientIp : "unknown"));
        rateLimiter.checkAndRecord("mobile:" + PURPOSE_FIRST_LOGIN + ":" + normalizedMobile);

        enforceResendCooldown(normalizedMobile, PURPOSE_FIRST_LOGIN);
        invalidateOutstandingOtps(normalizedMobile, PURPOSE_FIRST_LOGIN);

        String otpCode = generateSixDigitOtp();
        PasswordResetOtp otpEntity = new PasswordResetOtp();
        otpEntity.setMobileNumber(normalizedMobile);
        otpEntity.setPurpose(PURPOSE_FIRST_LOGIN);
        otpEntity.setEmail(user.getEmail());
        otpEntity.setOtpCode(null);
        otpEntity.setOtpHash(passwordEncoder.encode(otpCode));
        otpEntity.setExpiresAt(OffsetDateTime.now().plusSeconds(OTP_VALIDITY_SECONDS));
        otpEntity.setUsed(false);
        otpEntity.setAttemptCount(0);
        otpRepository.save(otpEntity);

        boolean smsDelivered = smsService.sendOtpSms(user.getMobileNumber(), otpCode, PURPOSE_FIRST_LOGIN);

        return new MobileOtpDispatchResponse(
                SmsService.maskMobile(normalizedMobile),
                "A 6-digit verification OTP has been sent to your registered mobile (" + SmsService.maskMobile(normalizedMobile) + ").",
                OTP_VALIDITY_SECONDS,
                RESEND_COOLDOWN_SECONDS,
                smsDelivered
        );
    }

    @Transactional(noRollbackFor = BadRequestException.class)
    public UserDto verifyFirstLoginOtp(UserPrincipal principal, String submittedOtp) {
        User user = loadStaffUserForFirstLogin(principal);
        if (user.isMobileVerified()) {
            throw new BadRequestException("Mobile number is already verified.");
        }

        String normalizedMobile = normalizeMobileKey(user.getMobileNumber());
        PasswordResetOtp otp = otpRepository
                .findTopByMobileNumberAndPurposeAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        normalizedMobile, PURPOSE_FIRST_LOGIN, OffsetDateTime.now())
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP. Please request a new OTP."));

        verifyOtpCodeAgainstHash(otp, submittedOtp, true);

        user.setMobileVerified(true);
        user.setMobileVerifiedAt(OffsetDateTime.now());
        user = userRepository.save(user);
        invalidateOutstandingOtps(normalizedMobile, PURPOSE_FIRST_LOGIN);

        return toUserDto(user);
    }

    @Transactional
    public LoginResponse completeFirstLoginPasswordChange(UserPrincipal principal, FirstLoginChangePasswordRequest request) {
        User user = loadStaffUserForFirstLogin(principal);
        if (!user.isMobileVerified()) {
            throw new BadRequestException("Complete mobile OTP verification before changing your temporary password.");
        }
        if (!user.isMustChangePassword()) {
            throw new BadRequestException("Temporary password has already been changed.");
        }

        validatePasswordPair(request.getNewPassword(), request.getConfirmPassword());

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword().trim()));
        user.setMustChangePassword(false);
        user.setTokenVersion(user.getTokenVersion() + 1);
        user = userRepository.save(user);

        StaffProfile profile = staffProfileRepository.findByUserId(user.getId()).orElse(null);
        UserPrincipal updatedPrincipal = new UserPrincipal(user, profile);
        Authentication auth = new UsernamePasswordAuthenticationToken(
                updatedPrincipal, null, updatedPrincipal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        String token = tokenProvider.generateToken(
                auth,
                updatedPrincipal.getUserId(),
                updatedPrincipal.getStaffProfileId(),
                updatedPrincipal.getStaffCode(),
                updatedPrincipal.getTokenVersion()
        );

        return new LoginResponse(token, expirationMs, toUserDto(user));
    }

    private User loadStaffUserForFirstLogin(UserPrincipal principal) {
        if (principal == null) {
            throw new BadRequestException("Authentication is required.");
        }
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (user.getRole() != Role.ROLE_STAFF) {
            throw new BadRequestException("First-time mobile verification applies only to staff accounts.");
        }
        return user;
    }

    private void enforceResendCooldown(String normalizedMobile, String purpose) {
        otpRepository.findTopByMobileNumberAndPurposeOrderByCreatedAtDesc(normalizedMobile, purpose)
                .ifPresent(latest -> {
                    if (!latest.isUsed()) {
                        long elapsed = Duration.between(latest.getCreatedAt(), OffsetDateTime.now()).getSeconds();
                        if (elapsed < RESEND_COOLDOWN_SECONDS) {
                            long remaining = RESEND_COOLDOWN_SECONDS - elapsed;
                            throw new OtpRateLimiter.RateLimitExceededException(
                                    "Please wait " + remaining + " seconds before requesting another OTP.");
                        }
                    }
                });
    }

    private void invalidateOutstandingOtps(String normalizedMobile, String purpose) {
        List<PasswordResetOtp> activeOtps = otpRepository.findAllByMobileNumberAndPurposeAndUsedFalse(normalizedMobile, purpose);
        if (!activeOtps.isEmpty()) {
            for (PasswordResetOtp existing : activeOtps) {
                existing.setUsed(true);
            }
            otpRepository.saveAll(activeOtps);
        }
    }

    private void verifyOtpCodeAgainstHash(PasswordResetOtp otp, String submittedOtp, boolean consumeOnMatch) {
        if (otp.getAttemptCount() >= MAX_ATTEMPTS) {
            otp.setUsed(true);
            otpRepository.save(otp);
            throw new BadRequestException("Maximum OTP verification attempts exceeded. Please request a new OTP.");
        }

        String cleanOtp = submittedOtp != null ? submittedOtp.trim() : "";
        boolean matched = otp.getOtpHash() != null && passwordEncoder.matches(cleanOtp, otp.getOtpHash());
        if (!matched) {
            otp.setAttemptCount(otp.getAttemptCount() + 1);
            otp.setLastAttemptAt(OffsetDateTime.now());
            if (otp.getAttemptCount() >= MAX_ATTEMPTS) {
                otp.setUsed(true);
            }
            otpRepository.save(otp);
            int remaining = Math.max(0, MAX_ATTEMPTS - otp.getAttemptCount());
            throw new BadRequestException(remaining > 0
                    ? "Incorrect OTP code. " + remaining + " attempt(s) remaining."
                    : "Maximum OTP verification attempts exceeded. Please request a new OTP.");
        }

        if (consumeOnMatch) {
            otp.setUsed(true);
            otp.setLastAttemptAt(OffsetDateTime.now());
            otpRepository.save(otp);
        }
    }

    private void validatePasswordPair(String newPassword, String confirmPassword) {
        String p1 = newPassword != null ? newPassword.trim() : "";
        String p2 = confirmPassword != null ? confirmPassword.trim() : "";
        if (!p1.equals(p2)) {
            throw new BadRequestException("Password and confirm password do not match.");
        }
        if (!PASSWORD_STRENGTH.matcher(p1).matches()) {
            throw new BadRequestException(
                    "Password must be at least 8 characters and include uppercase, lowercase, number, and special character.");
        }
    }

    private Optional<User> findEnabledUserByMobile(String normalizedMobile) {
        List<User> all = userRepository.findAll();
        return all.stream()
                .filter(User::isEnabled)
                .filter(u -> normalizeMobileKey(u.getMobileNumber()).equals(normalizedMobile))
                .findFirst();
    }

    private String generateSixDigitOtp() {
        return String.format("%06d", secureRandom.nextInt(1_000_000));
    }

    public static String normalizeMobileKey(String raw) {
        if (raw == null) return "";
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() > 10) {
            return digits.substring(digits.length() - 10);
        }
        return digits;
    }

    private UserDto toUserDto(User user) {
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
}

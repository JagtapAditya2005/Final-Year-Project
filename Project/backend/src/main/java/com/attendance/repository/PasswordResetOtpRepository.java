package com.attendance.repository;

import com.attendance.entity.PasswordResetOtp;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PasswordResetOtpRepository extends JpaRepository<PasswordResetOtp, Long> {

    Optional<PasswordResetOtp> findTopByEmailIgnoreCaseAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
            String email, OffsetDateTime now);

    List<PasswordResetOtp> findAllByEmailIgnoreCaseAndUsedFalse(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PasswordResetOtp> findTopByMobileNumberAndPurposeAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
            String mobileNumber, String purpose, OffsetDateTime now);

    Optional<PasswordResetOtp> findTopByMobileNumberAndPurposeOrderByCreatedAtDesc(
            String mobileNumber, String purpose);

    List<PasswordResetOtp> findAllByMobileNumberAndPurposeAndUsedFalse(
            String mobileNumber, String purpose);
}

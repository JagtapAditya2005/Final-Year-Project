package com.attendance.repository;

import com.attendance.entity.VerificationAttempt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

@Repository
public interface VerificationAttemptRepository extends JpaRepository<VerificationAttempt, Long> {
    Page<VerificationAttempt> findAllByOrderByAttemptedAtDesc(Pageable pageable);
    Page<VerificationAttempt> findBySessionIdOrderByAttemptedAtDesc(Long sessionId, Pageable pageable);
    long countBySuccess(boolean success);
    List<VerificationAttempt> findByStaffProfileIdOrderByAttemptedAtDesc(Long staffProfileId);
    long countByAttemptedAtBetween(OffsetDateTime start, OffsetDateTime end);
}

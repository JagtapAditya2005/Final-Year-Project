package com.attendance.repository;

import com.attendance.entity.VerificationTiming;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface VerificationTimingRepository extends JpaRepository<VerificationTiming, Long> {
    List<VerificationTiming> findTop50ByOrderByCreatedAtDesc();
    List<VerificationTiming> findTop20ByStaffProfileIdOrderByCreatedAtDesc(Long staffProfileId);
}

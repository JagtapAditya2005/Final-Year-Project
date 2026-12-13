package com.attendance.repository;

import com.attendance.entity.AttendancePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AttendancePolicyRepository extends JpaRepository<AttendancePolicy, Long> {
    Optional<AttendancePolicy> findByPolicyName(String policyName);
    Optional<AttendancePolicy> findFirstByActiveTrueOrderByIdAsc();
}

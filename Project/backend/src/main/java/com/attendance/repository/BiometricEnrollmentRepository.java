package com.attendance.repository;

import com.attendance.entity.BiometricEnrollment;
import com.attendance.entity.EnrollmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface BiometricEnrollmentRepository extends JpaRepository<BiometricEnrollment, Long> {
    Optional<BiometricEnrollment> findByStaffProfileId(Long staffProfileId);
    List<BiometricEnrollment> findByStaffProfileIdIn(Collection<Long> staffProfileIds);
    Optional<BiometricEnrollment> findByStaffProfileStaffCode(String staffCode);
    long countByStatus(EnrollmentStatus status);
}

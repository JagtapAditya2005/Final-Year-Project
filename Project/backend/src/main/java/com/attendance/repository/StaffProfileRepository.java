package com.attendance.repository;

import com.attendance.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StaffProfileRepository extends JpaRepository<StaffProfile, Long>, JpaSpecificationExecutor<StaffProfile> {
    Optional<StaffProfile> findByStaffCode(String staffCode);
    Optional<StaffProfile> findByUserId(Long userId);
    Optional<StaffProfile> findByEmail(String email);
    boolean existsByStaffCode(String staffCode);
    boolean existsByEmail(String email);

    java.util.List<StaffProfile> findByActiveTrue();
    java.util.List<StaffProfile> findByActiveTrueAndDepartmentIgnoreCase(String department);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT s.department FROM StaffProfile s WHERE s.department IS NOT NULL AND TRIM(s.department) != '' ORDER BY s.department")
    java.util.List<String> findDistinctDepartments();

    @org.springframework.data.jpa.repository.Query("SELECT s.staffCode FROM StaffProfile s WHERE s.staffCode IS NOT NULL")
    java.util.List<String> findAllStaffCodes();
}

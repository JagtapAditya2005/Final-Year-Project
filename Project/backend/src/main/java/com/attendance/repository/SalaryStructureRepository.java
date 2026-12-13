package com.attendance.repository;

import com.attendance.entity.SalaryStructure;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SalaryStructureRepository extends JpaRepository<SalaryStructure, Long> {
    Optional<SalaryStructure> findByStaffProfileId(Long staffProfileId);
}

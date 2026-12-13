package com.attendance.repository;

import com.attendance.entity.SalaryDeduction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SalaryDeductionRepository extends JpaRepository<SalaryDeduction, Long> {
    Optional<SalaryDeduction> findByStaffProfileIdAndPayrollYearAndPayrollMonth(Long staffProfileId, int year, int month);
    List<SalaryDeduction> findByPayrollYearAndPayrollMonthOrderByStaffProfileStaffCodeAsc(int year, int month);
    List<SalaryDeduction> findByStaffProfileIdOrderByPayrollYearDescPayrollMonthDesc(Long staffProfileId);
}

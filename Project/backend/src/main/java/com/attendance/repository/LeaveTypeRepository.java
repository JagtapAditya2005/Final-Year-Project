package com.attendance.repository;

import com.attendance.entity.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, Long> {
    Optional<LeaveType> findByCodeIgnoreCase(String code);
    List<LeaveType> findByActiveTrueOrderByIdAsc();
}

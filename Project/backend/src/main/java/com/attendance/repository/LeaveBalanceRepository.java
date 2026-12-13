package com.attendance.repository;

import com.attendance.entity.LeaveBalance;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, Long> {
    List<LeaveBalance> findByStaffProfileIdAndLeaveYearOrderByLeaveTypeIdAsc(Long staffProfileId, int leaveYear);
    Optional<LeaveBalance> findByStaffProfileIdAndLeaveTypeIdAndLeaveYear(Long staffProfileId, Long leaveTypeId, int leaveYear);
    List<LeaveBalance> findByLeaveYearOrderByStaffProfileIdAscLeaveTypeIdAsc(int leaveYear);
}

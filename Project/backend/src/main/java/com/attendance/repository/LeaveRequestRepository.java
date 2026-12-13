package com.attendance.repository;

import com.attendance.entity.LeaveRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByStaffProfileIdOrderByCreatedAtDesc(Long staffProfileId);
    List<LeaveRequest> findAllByOrderByCreatedAtDesc();
    List<LeaveRequest> findByStatusOrderByCreatedAtDesc(String status);
    List<LeaveRequest> findByStaffProfileIdAndStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Long staffProfileId, String status, LocalDate endDate, LocalDate startDate);
}

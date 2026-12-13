package com.attendance.repository;

import com.attendance.entity.OnDutyRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface OnDutyRequestRepository extends JpaRepository<OnDutyRequest, Long> {
    List<OnDutyRequest> findByStaffProfileIdOrderByCreatedAtDesc(Long staffProfileId);
    List<OnDutyRequest> findAllByOrderByCreatedAtDesc();
    List<OnDutyRequest> findByStatusOrderByCreatedAtDesc(String status);
    List<OnDutyRequest> findByStaffProfileIdAndStatusAndDutyDateLessThanEqualAndEndDateGreaterThanEqual(
            Long staffProfileId, String status, LocalDate endDate, LocalDate startDate);
}

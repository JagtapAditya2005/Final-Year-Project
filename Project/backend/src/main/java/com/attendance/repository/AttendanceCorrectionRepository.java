package com.attendance.repository;

import com.attendance.entity.AttendanceCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, Long> {
    List<AttendanceCorrection> findByStaffProfileIdOrderByCreatedAtDesc(Long staffProfileId);
    List<AttendanceCorrection> findAllByOrderByCreatedAtDesc();
    List<AttendanceCorrection> findByApprovalStatusOrderByCreatedAtDesc(String approvalStatus);
    List<AttendanceCorrection> findByAttendanceRecordIdOrderByCreatedAtDesc(Long attendanceRecordId);
}

package com.attendance.repository;

import com.attendance.entity.AttendanceRecord;
import com.attendance.entity.AttendanceStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long>, JpaSpecificationExecutor<AttendanceRecord> {

    boolean existsBySessionIdAndStaffProfileId(Long sessionId, Long staffProfileId);

    Optional<AttendanceRecord> findBySessionIdAndStaffProfileId(Long sessionId, Long staffProfileId);

    List<AttendanceRecord> findBySessionId(Long sessionId);

    long countBySessionIdAndStatusIn(Long sessionId, List<AttendanceStatus> statuses);

    @Query("SELECT COUNT(r) FROM AttendanceRecord r WHERE r.markedAt >= :startOfDay AND r.markedAt <= :endOfDay AND r.status IN ('PRESENT', 'MANUALLY_VERIFIED')")
    long countTodayRecords(@Param("startOfDay") OffsetDateTime startOfDay, @Param("endOfDay") OffsetDateTime endOfDay);

    @Query("SELECT COUNT(r) FROM AttendanceRecord r WHERE r.markedAt >= :startOfDay AND r.markedAt <= :endOfDay AND r.status = 'ABSENT'")
    long countTodayAbsentRecords(@Param("startOfDay") OffsetDateTime startOfDay, @Param("endOfDay") OffsetDateTime endOfDay);

    @Query("SELECT r.staffProfile.department, COUNT(r) FROM AttendanceRecord r " +
           "WHERE r.markedAt >= :startOfDay AND r.markedAt <= :endOfDay AND r.status IN ('PRESENT', 'MANUALLY_VERIFIED') GROUP BY r.staffProfile.department")
    List<Object[]> countDepartmentAttendanceToday(@Param("startOfDay") OffsetDateTime startOfDay, @Param("endOfDay") OffsetDateTime endOfDay);

    @Query("SELECT COUNT(r) FROM AttendanceRecord r WHERE r.staffProfile.id = :staffProfileId AND r.status IN ('PRESENT', 'MANUALLY_VERIFIED')")
    long countPresentByStaffProfileId(@Param("staffProfileId") Long staffProfileId);

    @Query("SELECT COUNT(r) FROM AttendanceRecord r WHERE r.staffProfile.id = :staffProfileId AND r.status = 'ABSENT'")
    long countAbsentByStaffProfileId(@Param("staffProfileId") Long staffProfileId);

    @Query("SELECT COUNT(r) FROM AttendanceRecord r WHERE r.staffProfile.id = :staffProfileId AND r.markedAt >= :start AND r.markedAt <= :end AND r.status IN :statuses")
    long countStaffDayRecords(
            @Param("staffProfileId") Long staffProfileId,
            @Param("start") OffsetDateTime start,
            @Param("end") OffsetDateTime end,
            @Param("statuses") List<AttendanceStatus> statuses
    );

    List<AttendanceRecord> findByStaffProfileIdAndMarkedAtBetweenOrderByMarkedAtDesc(
            Long staffProfileId, OffsetDateTime start, OffsetDateTime end);

    long countByStaffProfileId(Long staffProfileId);
}

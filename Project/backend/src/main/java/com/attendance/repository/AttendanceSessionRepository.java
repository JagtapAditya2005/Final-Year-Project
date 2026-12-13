package com.attendance.repository;

import com.attendance.entity.AttendanceSession;
import com.attendance.entity.SessionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

@Repository
public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, Long> {

    List<AttendanceSession> findByStatus(SessionStatus status);

    @Query("SELECT s FROM AttendanceSession s WHERE s.status = 'ACTIVE' AND :now BETWEEN s.startTime AND s.endTime ORDER BY s.startTime DESC")
    List<AttendanceSession> findActiveSessionsAt(@Param("now") OffsetDateTime now);

    @Query("SELECT s FROM AttendanceSession s WHERE s.status = 'ACTIVE' AND s.endTime < :now")
    List<AttendanceSession> findExpiredActiveSessions(@Param("now") OffsetDateTime now);

    Page<AttendanceSession> findAllByOrderByCreatedAtDesc(Pageable pageable);
}

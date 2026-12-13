package com.attendance.service;

import com.attendance.common.HaversineDistanceCalculator;
import com.attendance.dto.SessionDtos.CreateSessionRequest;
import com.attendance.dto.SessionDtos.SessionResponseDto;
import com.attendance.entity.AttendancePolicy;
import com.attendance.entity.AttendanceRecord;
import com.attendance.entity.AttendanceSession;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.SessionStatus;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.User;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.AttendancePolicyRepository;
import com.attendance.repository.AttendanceRecordRepository;
import com.attendance.repository.AttendanceSessionRepository;
import com.attendance.repository.StaffProfileRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class AttendanceSessionService {

    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final StaffProfileRepository staffProfileRepository;

    @Autowired(required = false)
    private AttendancePolicyRepository attendancePolicyRepository;

    public AttendanceSessionService(
            AttendanceSessionRepository sessionRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            StaffProfileRepository staffProfileRepository) {
        this.sessionRepository = sessionRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.staffProfileRepository = staffProfileRepository;
    }

    @Transactional
    public SessionResponseDto createSession(CreateSessionRequest request, User createdBy) {
        // Validate coordinates
        HaversineDistanceCalculator.validateCoordinates(request.getCenterLatitude(), request.getCenterLongitude());

        // Validate time range
        if (request.getStartTime().isAfter(request.getEndTime()) || request.getStartTime().isEqual(request.getEndTime())) {
            throw new BadRequestException("Session start time must be strictly before end time");
        }

        if (request.getPermittedRadiusMeters() == null || request.getPermittedRadiusMeters() < 5.0) {
            throw new BadRequestException("Permitted radius must be at least 5.0 meters");
        }

        SessionStatus initialStatus = SessionStatus.ACTIVE;
        OffsetDateTime now = OffsetDateTime.now();
        if (now.isBefore(request.getStartTime())) {
            initialStatus = SessionStatus.SCHEDULED;
        }

        String dept = request.getDepartment();
        if (dept != null) {
            dept = dept.trim();
            if (dept.isEmpty() || "ALL".equalsIgnoreCase(dept) || "All Departments".equalsIgnoreCase(dept)) {
                dept = null;
            }
        }

        AttendanceSession session = new AttendanceSession(
                request.getName(),
                request.getDescription(),
                dept,
                request.getStartTime(),
                request.getEndTime(),
                request.getCenterLatitude(),
                request.getCenterLongitude(),
                request.getPermittedRadiusMeters(),
                initialStatus,
                createdBy
        );
        if (request.getLocationCapturedAt() != null) {
            session.setLocationCapturedAt(request.getLocationCapturedAt());
        }

        session = sessionRepository.save(session);
        // Absent records must NEVER be pre-populated when creating/scheduling a session.
        // Absentee finalization occurs only after the session end deadline passes (autoExpireSessions).
        return mapToDto(session);
    }

    @Transactional(readOnly = true)
    public List<SessionResponseDto> getActiveSessions() {
        OffsetDateTime now = OffsetDateTime.now();
        return sessionRepository.findActiveSessionsAt(now).stream()
                .map(this::mapToDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SessionResponseDto> getActiveSessionsForUser(com.attendance.config.UserPrincipal principal) {
        List<SessionResponseDto> active = getActiveSessions();
        if (principal == null || principal.getRole() == null
                || !"ROLE_STAFF".equalsIgnoreCase(principal.getRole().name())) {
            return active;
        }
        StaffProfile staff = null;
        if (principal.getStaffProfileId() != null) {
            staff = staffProfileRepository.findById(principal.getStaffProfileId()).orElse(null);
        } else if (principal.getStaffCode() != null) {
            staff = staffProfileRepository.findByStaffCode(principal.getStaffCode()).orElse(null);
        }
        if (staff == null || staff.getDepartment() == null || staff.getDepartment().isBlank()) {
            return active;
        }
        String staffDept = staff.getDepartment().trim();
        return active.stream()
                .filter(s -> s.getDepartment() == null
                        || s.getDepartment().isBlank()
                        || "ALL".equalsIgnoreCase(s.getDepartment().trim())
                        || s.getDepartment().trim().equalsIgnoreCase(staffDept))
                .toList();
    }

    @Transactional(readOnly = true)
    public SessionResponseDto getSessionById(Long sessionId) {
        AttendanceSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found with id: " + sessionId));
        return mapToDto(session);
    }

    @Transactional(readOnly = true)
    public Page<SessionResponseDto> getAllSessions(Pageable pageable) {
        return sessionRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(this::mapToDto);
    }

    @Transactional
    public SessionResponseDto closeSession(Long sessionId, User user) {
        AttendanceSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found with id: " + sessionId));

        if (session.getStatus() == SessionStatus.CLOSED) {
            throw new BadRequestException("Session is already closed");
        }

        session.setStatus(SessionStatus.CLOSED);
        session = sessionRepository.save(session);
        return mapToDto(session);
    }

    @Scheduled(fixedRate = 60000) // Every minute check for expired active sessions
    @Transactional
    public void autoExpireSessions() {
        OffsetDateTime now = OffsetDateTime.now();
        List<AttendanceSession> expired = sessionRepository.findExpiredActiveSessions(now);
        for (AttendanceSession session : expired) {
            session.setStatus(SessionStatus.EXPIRED);
            sessionRepository.save(session);
            finalizeAbsenteesForEndedSession(session);
        }
    }

    /**
     * Finalize ABSENT records strictly after an attendance session deadline has passed,
     * preserving existing PRESENT / MANUALLY_VERIFIED / HALF_DAY / EXCUSED / ON_DUTY records.
     */
    @Transactional
    public int finalizeAbsenteesForEndedSession(AttendanceSession session) {
        if (session == null || session.getEndTime() == null || session.getEndTime().isAfter(OffsetDateTime.now())) {
            return 0;
        }
        String dept = session.getDepartment();
        List<StaffProfile> targetMembers = (dept != null && !dept.isBlank())
                ? staffProfileRepository.findByActiveTrueAndDepartmentIgnoreCase(dept)
                : staffProfileRepository.findByActiveTrue();

        List<AttendanceRecord> finalizedAbsents = new ArrayList<>();
        for (StaffProfile member : targetMembers) {
            if (!attendanceRecordRepository.existsBySessionIdAndStaffProfileId(session.getId(), member.getId())) {
                AttendanceRecord absent = AttendanceRecord.createDefaultAbsent(session, member);
                absent.setMarkedAt(session.getEndTime());
                absent.setRemarks("Finalized absent after session end deadline");
                finalizedAbsents.add(absent);
            }
        }
        if (!finalizedAbsents.isEmpty()) {
            attendanceRecordRepository.saveAll(finalizedAbsents);
        }
        return finalizedAbsents.size();
    }

    public SessionResponseDto mapToDto(AttendanceSession session) {
        SessionResponseDto dto = new SessionResponseDto();
        dto.setId(session.getId());
        dto.setName(session.getName());
        dto.setDescription(session.getDescription());
        dto.setStartTime(session.getStartTime());
        dto.setEndTime(session.getEndTime());
        dto.setCenterLatitude(session.getCenterLatitude());
        dto.setCenterLongitude(session.getCenterLongitude());
        dto.setCenterAccuracyMeters(session.getCenterAccuracyMeters());
        dto.setLocationCapturedAt(session.getLocationCapturedAt());
        dto.setAccuracyWarning(false);
        dto.setPermittedRadiusMeters(session.getPermittedRadiusMeters());
        dto.setDepartment(session.getDepartment());
        dto.setStatus(session.getStatus());
        dto.setCreatedByName(session.getCreatedBy() != null ? session.getCreatedBy().getUsername() : "System");
        dto.setCurrentlyActive(session.isCurrentlyActive());
        dto.setCreatedAt(session.getCreatedAt());

        long count = attendanceRecordRepository.countBySessionIdAndStatusIn(
                session.getId(),
                List.of(AttendanceStatus.PRESENT, AttendanceStatus.MANUALLY_VERIFIED, AttendanceStatus.HALF_DAY)
        );
        dto.setAttendeesCount(count);

        return dto;
    }

    @Transactional(readOnly = true)
    public List<String> getDistinctDepartments() {
        return staffProfileRepository.findDistinctDepartments();
    }
}

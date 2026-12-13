package com.attendance.service;

import com.attendance.common.HaversineDistanceCalculator;
import com.attendance.config.UserPrincipal;
import com.attendance.dto.AttendanceDtos.*;
import com.attendance.dto.BiometricDtos.BiometricVerifyRequest;
import com.attendance.dto.BiometricDtos.BiometricVerifyResponse;
import com.attendance.entity.*;
import com.attendance.exception.*;
import com.attendance.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Base64;

@Service
public class AttendanceProcessingService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceProcessingService.class);

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final VerificationAttemptRepository verificationAttemptRepository;
    private final AuditLogRepository auditLogRepository;
    private final BiometricService biometricService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AttendancePolicyRepository attendancePolicyRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BiometricEnrollmentRepository biometricEnrollmentRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AttendanceCorrectionRepository attendanceCorrectionRepository;

    public AttendanceProcessingService(
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            StaffProfileRepository staffProfileRepository,
            VerificationAttemptRepository verificationAttemptRepository,
            AuditLogRepository auditLogRepository,
            BiometricService biometricService) {
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.verificationAttemptRepository = verificationAttemptRepository;
        this.auditLogRepository = auditLogRepository;
        this.biometricService = biometricService;
    }

    @Transactional
    public AttendanceResponseDto markAttendance(MarkAttendanceRequest request, UserPrincipal principal, String clientIp) {
        log.info("Processing attendance mark request for session {} from authenticated user '{}'",
                request.getSessionId(), principal.getUsername());

        StaffProfile staff = resolveActiveStaff(principal);
        ensureBiometricEnrolledIfConfigured(staff);
        AttendanceSession session = validateSessionForStaff(
                request.getSessionId(), staff, request.getLatitude(), request.getLongitude(), clientIp);
        java.util.Optional<AttendanceRecord> existingRecordOpt = ensureNotDuplicate(
                session, staff, request.getLatitude(), request.getLongitude(), clientIp);

        // 4. Haversine Distance Validation on Backend
        HaversineDistanceCalculator.validateCoordinates(request.getLatitude(), request.getLongitude());

        double distanceMeters = HaversineDistanceCalculator.calculateDistanceMeters(
                session.getCenterLatitude(), session.getCenterLongitude(),
                request.getLatitude(), request.getLongitude()
        );

        if (distanceMeters > session.getPermittedRadiusMeters()) {
            String reason = String.format(
                    "Outside geofence perimeter. Distance: %.1fm exceeds permitted radius: %.1fm",
                    distanceMeters, session.getPermittedRadiusMeters());
            recordAttempt(session, staff, false, reason, distanceMeters, null,
                    request.getLatitude(), request.getLongitude(), clientIp);
            throw new GeofenceException(
                    reason, distanceMeters, session.getPermittedRadiusMeters(),
                    false, null
            );
        }

        // 5. Decode Image and Execute Biometric Verification
        byte[] imageBytes = decodeBase64Image(request.getImageBase64());
        BiometricVerifyRequest bioRequest = new BiometricVerifyRequest(
                staff.getStaffCode(),
                staff.getFirstName(),
                imageBytes
        );

        BiometricVerifyResponse bioResponse = biometricService.verifyStaffIdentity(bioRequest);

        if (!bioResponse.isMatch()) {
            String failureReason = "Biometric mismatch: " + (bioResponse.getMessage() != null ? bioResponse.getMessage() : "Face did not match staff identity");
            recordAttempt(session, staff, false, failureReason, distanceMeters, bioResponse.getConfidence(),
                    request.getLatitude(), request.getLongitude(), clientIp);
            throw new BiometricVerificationException(failureReason, bioResponse.getConfidence(), failureReason);
        }

        if (bioResponse.getVerifiedStaffId() != null && !bioResponse.getVerifiedStaffId().equalsIgnoreCase(staff.getStaffCode())) {
            String reason = String.format("Identity mismatch: Face recognized as '%s' but authenticated staff is '%s'",
                    bioResponse.getVerifiedStaffId(), staff.getStaffCode());
            recordAttempt(session, staff, false, reason, distanceMeters, bioResponse.getConfidence(),
                    request.getLatitude(), request.getLongitude(), clientIp);
            throw new BiometricVerificationException(reason, bioResponse.getConfidence(), reason);
        }

        return persistVerifiedAttendance(
                session,
                staff,
                existingRecordOpt,
                distanceMeters,
                bioResponse.getConfidence(),
                request.getLatitude(),
                request.getLongitude(),
                "BIOMETRIC_GEOFENCE",
                request.getDeviceInfo(),
                "Attendance marked via face biometric and campus GPS geofence",
                clientIp
        );
    }

    public StaffProfile resolveActiveStaff(UserPrincipal principal) {
        StaffProfile staff = null;
        if (principal.getStaffProfileId() != null) {
            staff = staffProfileRepository.findById(principal.getStaffProfileId()).orElse(null);
        } else if (principal.getStaffCode() != null) {
            staff = staffProfileRepository.findByStaffCode(principal.getStaffCode()).orElse(null);
        } else {
            staff = staffProfileRepository.findByUserId(principal.getUserId()).orElse(null);
        }

        if (staff == null) {
            throw new BadRequestException("Current authenticated user is not linked to an active staff profile");
        }
        if (!staff.isActive()) {
            throw new BadRequestException("Staff profile is inactive. Please contact the administrator.");
        }
        return staff;
    }

    public AttendanceSession validateSessionForStaff(
            Long sessionId, StaffProfile staff, Double latitude, Double longitude, String clientIp) {
        AttendanceSession session = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found with id: " + sessionId));

        OffsetDateTime now = OffsetDateTime.now();
        if (session.getStatus() != SessionStatus.ACTIVE || now.isBefore(session.getStartTime()) || now.isAfter(session.getEndTime())) {
            recordAttempt(session, staff, false, "Session is not active or has ended", null, null,
                    latitude, longitude, clientIp);
            throw new BadRequestException("This attendance session is currently not active or has already ended.");
        }

        if (session.getDepartment() != null && !session.getDepartment().isBlank() && !"ALL".equalsIgnoreCase(session.getDepartment())) {
            if (staff.getDepartment() == null || !staff.getDepartment().equalsIgnoreCase(session.getDepartment().trim())) {
                String deptMsg = String.format("This session is restricted to '%s' department. Your department is '%s'.",
                        session.getDepartment(), staff.getDepartment() != null ? staff.getDepartment() : "Unassigned");
                recordAttempt(session, staff, false, deptMsg, null, null,
                        latitude, longitude, clientIp);
                throw new BadRequestException(deptMsg);
            }
        }
        return session;
    }

    public void ensureBiometricEnrolledIfConfigured(StaffProfile staff) {
        if (biometricEnrollmentRepository == null) return;
        var opt = biometricEnrollmentRepository.findByStaffProfileId(staff.getId());
        if (opt.isPresent() && (opt.get().getStatus() != EnrollmentStatus.ENROLLED || opt.get().getDeletedAt() != null)) {
            throw new BiometricVerificationException(
                    "NOT_ENROLLED: Staff biometric enrollment is required before attendance verification.",
                    0.0,
                    "NOT_ENROLLED"
            );
        }
    }

    public java.util.Optional<AttendanceRecord> ensureNotDuplicate(
            AttendanceSession session, StaffProfile staff, Double latitude, Double longitude, String clientIp) {
        return ensureAllowedForRequestType(session, staff, "CHECK_IN", latitude, longitude, clientIp);
    }

    public java.util.Optional<AttendanceRecord> ensureAllowedForRequestType(
            AttendanceSession session, StaffProfile staff, String requestType,
            Double latitude, Double longitude, String clientIp) {
        java.util.Optional<AttendanceRecord> existingRecordOpt =
                attendanceRecordRepository.findBySessionIdAndStaffProfileId(session.getId(), staff.getId());
        boolean isCheckOut = "CHECK_OUT".equalsIgnoreCase(requestType);
        if (isCheckOut) {
            if (existingRecordOpt.isEmpty()) {
                throw new BadRequestException("Cannot check out before checking in to this session.");
            }
            AttendanceRecord existing = existingRecordOpt.get();
            if (existing.getCheckOutAt() != null) {
                throw new ConflictException("Check-out has already been recorded for this session.");
            }
            if (existing.getStatus() != AttendanceStatus.PRESENT
                    && existing.getStatus() != AttendanceStatus.MANUALLY_VERIFIED
                    && existing.getStatus() != AttendanceStatus.HALF_DAY) {
                throw new BadRequestException("Cannot check out before checking in to this session.");
            }
            return existingRecordOpt;
        }
        if (existingRecordOpt.isPresent()) {
            AttendanceRecord existing = existingRecordOpt.get();
            if (existing.getStatus() == AttendanceStatus.PRESENT
                    || existing.getStatus() == AttendanceStatus.MANUALLY_VERIFIED
                    || existing.getStatus() == AttendanceStatus.HALF_DAY) {
                recordAttempt(session, staff, false, "Duplicate attendance attempt", null, null,
                        latitude, longitude, clientIp);
                throw new ConflictException("Attendance has already been marked and recorded for this session.");
            }
        }
        return existingRecordOpt;
    }

    @Transactional
    public AttendanceResponseDto persistVerifiedAttendance(
            AttendanceSession session,
            StaffProfile staff,
            java.util.Optional<AttendanceRecord> existingRecordOpt,
            double distanceMeters,
            Double confidence,
            Double latitude,
            Double longitude,
            String verificationMethod,
            String deviceInfo,
            String remarks,
            String clientIp) {
        return persistVerifiedAttendance(
                session, staff, existingRecordOpt, distanceMeters, confidence,
                latitude, longitude, verificationMethod, deviceInfo, remarks, clientIp, null);
    }

    @Transactional
    public AttendanceResponseDto persistVerifiedAttendance(
            AttendanceSession session,
            StaffProfile staff,
            java.util.Optional<AttendanceRecord> existingRecordOpt,
            double distanceMeters,
            Double confidence,
            Double latitude,
            Double longitude,
            String verificationMethod,
            String deviceInfo,
            String remarks,
            String clientIp,
            String verificationSessionId) {
        double safeConfidence = confidence != null ? confidence : 1.0;
        OffsetDateTime now = OffsetDateTime.now();
        AttendancePolicy policy = getActivePolicy();
        try {
            AttendanceRecord record = existingRecordOpt.orElseGet(AttendanceRecord::new);
            record.setSession(session);
            record.setStaffProfile(staff);
            record.setStatus(AttendanceStatus.PRESENT);
            record.setMarkedAt(now);
            record.setDistanceMeters(distanceMeters);
            record.setConfidenceScore(safeConfidence);
            record.setVerificationMethod(verificationMethod);
            record.setIpAddress(clientIp);
            record.setDeviceInfo(deviceInfo);
            record.setRemarks(remarks);
            record.setVerificationSessionId(verificationSessionId);

            if (policy != null) {
                LocalTime checkInLocal = now.toLocalTime();
                LocalTime graceDeadline = policy.getShiftStartTime().plusMinutes(policy.getGraceMinutes());
                if (checkInLocal.isAfter(graceDeadline)) {
                    int lateMins = (int) Duration.between(policy.getShiftStartTime(), checkInLocal).toMinutes();
                    record.setLate(true);
                    record.setLateMinutes(Math.max(0, lateMins));
                } else {
                    record.setLate(false);
                    record.setLateMinutes(0);
                }
            }

            record = attendanceRecordRepository.saveAndFlush(record);

            recordAttempt(session, staff, true, "Verification and Geofence passed", distanceMeters,
                    safeConfidence, latitude, longitude, clientIp);

            AuditLog audit = new AuditLog(
                    staff.getUser(),
                    "ATTENDANCE_MARKED",
                    "AttendanceRecord",
                    String.valueOf(record.getId()),
                    String.format("Attendance marked for staff %s in session %s. Distance: %.1fm, Confidence: %.2f",
                            staff.getStaffCode(), session.getName(), distanceMeters, safeConfidence),
                    clientIp
            );
            auditLogRepository.save(audit);

            return mapToDto(record);

        } catch (DataIntegrityViolationException dive) {
            log.warn("Concurrent duplicate attendance prevented by unique constraint for staff {} in session {}",
                    staff.getStaffCode(), session.getId());
            throw new ConflictException("Attendance has already been recorded for this session.");
        }
    }

    @Transactional
    public AttendanceResponseDto persistCheckOut(
            AttendanceSession session,
            StaffProfile staff,
            AttendanceRecord existingRecord,
            double distanceMeters,
            Double confidence,
            Double latitude,
            Double longitude,
            String remarks,
            String clientIp,
            String verificationSessionId) {
        double safeConfidence = confidence != null ? confidence : 1.0;
        OffsetDateTime checkOutAt = OffsetDateTime.now();
        AttendancePolicy policy = getActivePolicy();

        existingRecord.setCheckOutAt(checkOutAt);
        existingRecord.setCheckOutLatitude(latitude);
        existingRecord.setCheckOutLongitude(longitude);
        existingRecord.setCheckOutDistanceMeters(distanceMeters);
        existingRecord.setCheckOutConfidenceScore(safeConfidence);
        if (verificationSessionId != null) {
            existingRecord.setVerificationSessionId(verificationSessionId);
        }

        int workedMins = (int) Math.max(0, Duration.between(existingRecord.getMarkedAt(), checkOutAt).toMinutes());
        existingRecord.setWorkedMinutes(workedMins);

        if (policy != null) {
            LocalTime checkOutLocal = checkOutAt.toLocalTime();
            LocalTime earlyThreshold = policy.getShiftEndTime().minusMinutes(policy.getEarlyLeaveGraceMinutes());
            if (checkOutLocal.isBefore(earlyThreshold)) {
                int earlyMins = (int) Duration.between(checkOutLocal, policy.getShiftEndTime()).toMinutes();
                existingRecord.setEarlyLeave(true);
                existingRecord.setEarlyLeaveMinutes(Math.max(0, earlyMins));
            }
            if (workedMins < policy.getHalfDayThresholdMinutes()) {
                existingRecord.setHalfDay(true);
                existingRecord.setStatus(AttendanceStatus.HALF_DAY);
            }
        }
        if (remarks != null && !remarks.isBlank()) {
            existingRecord.setRemarks((existingRecord.getRemarks() != null ? existingRecord.getRemarks() + " | " : "") + remarks);
        }

        AttendanceRecord saved = attendanceRecordRepository.saveAndFlush(existingRecord);
        recordAttempt(session, staff, true, "Check-out verification passed", distanceMeters,
                safeConfidence, latitude, longitude, clientIp);

        auditLogRepository.save(new AuditLog(
                staff.getUser(),
                "ATTENDANCE_CHECK_OUT",
                "AttendanceRecord",
                String.valueOf(saved.getId()),
                String.format("Check-out recorded for %s. Worked %d mins.", staff.getStaffCode(), workedMins),
                clientIp
        ));
        return mapToDto(saved);
    }

    private AttendancePolicy getActivePolicy() {
        if (attendancePolicyRepository == null) return null;
        return attendancePolicyRepository.findFirstByActiveTrueOrderByIdAsc().orElse(null);
    }

    @Transactional(readOnly = true)
    public Long resolveStaffProfileId(UserPrincipal principal) {
        if (principal == null) return null;
        if (principal.getStaffProfileId() != null) {
            return principal.getStaffProfileId();
        }
        if (principal.getStaffCode() != null) {
            StaffProfile sp = staffProfileRepository.findByStaffCode(principal.getStaffCode()).orElse(null);
            if (sp != null) return sp.getId();
        }
        if (principal.getUserId() != null) {
            StaffProfile sp = staffProfileRepository.findByUserId(principal.getUserId()).orElse(null);
            if (sp != null) return sp.getId();
        }
        return null;
    }

    @Transactional(readOnly = true)
    public Page<AttendanceResponseDto> getAttendanceRecords(
            Long sessionId, Long staffProfileId, String staffSearch, String department, AttendanceStatus status,
            OffsetDateTime fromTime, OffsetDateTime toTime, Pageable pageable) {

        Specification<AttendanceRecord> spec = AttendanceRecordSpecification.filter(
                sessionId, staffProfileId, staffSearch, department, status, fromTime, toTime
        );
        return attendanceRecordRepository.findAll(spec, pageable).map(this::mapToDto);
    }

    @Transactional(readOnly = true)
    public Page<AttendanceResponseDto> getAttendanceRecords(
            Long sessionId, Long staffProfileId, String department, AttendanceStatus status,
            OffsetDateTime fromTime, OffsetDateTime toTime, Pageable pageable) {
        return getAttendanceRecords(sessionId, staffProfileId, null, department, status, fromTime, toTime, pageable);
    }

    @Transactional(readOnly = true)
    public AttendanceResponseDto getAttendanceById(Long attendanceId) {
        AttendanceRecord record = attendanceRecordRepository.findById(attendanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found with id: " + attendanceId));
        return mapToDto(record);
    }

    @Transactional
    public AttendanceResponseDto correctAttendance(Long attendanceId, ManualCorrectionRequest request, User correctedByUser) {
        AttendanceRecord record = attendanceRecordRepository.findById(attendanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found with id: " + attendanceId));

        AttendanceStatus prevStatus = record.getStatus();
        record.setStatus(request.getStatus());
        record.setHalfDay(request.getStatus() == AttendanceStatus.HALF_DAY);
        record.setCorrected(true);
        record.setCorrectedBy(correctedByUser);
        record.setCorrectionReason(request.getReason());
        record.setCorrectedAt(OffsetDateTime.now());

        record = attendanceRecordRepository.save(record);

        if (attendanceCorrectionRepository != null) {
            AttendanceCorrection hist = new AttendanceCorrection();
            hist.setAttendanceRecord(record);
            hist.setStaffProfile(record.getStaffProfile());
            hist.setRequestedBy(correctedByUser);
            hist.setPreviousStatus(prevStatus);
            hist.setRequestedStatus(request.getStatus());
            hist.setReason(request.getReason());
            hist.setApprovalStatus("APPROVED");
            hist.setReviewedBy(correctedByUser);
            hist.setReviewedAt(OffsetDateTime.now());
            hist.setReviewRemarks("Direct admin/teacher correction");
            attendanceCorrectionRepository.save(hist);
        }

        AuditLog audit = new AuditLog(
                correctedByUser,
                "ATTENDANCE_MANUAL_CORRECTION",
                "AttendanceRecord",
                String.valueOf(record.getId()),
                String.format("Status updated from %s to %s. Reason: %s", prevStatus, request.getStatus(), request.getReason()),
                null
        );
        auditLogRepository.save(audit);

        return mapToDto(record);
    }

    public void recordAttempt(AttendanceSession session, StaffProfile staff, boolean success, String reason,
                              Double distance, Double confidence, Double lat, Double lon, String ip) {
        VerificationAttempt attempt = new VerificationAttempt(
                session, staff, success, reason, distance, confidence, lat, lon, ip
        );
        verificationAttemptRepository.save(attempt);
    }

    private byte[] decodeBase64Image(String base64Image) {
        if (base64Image == null || base64Image.trim().isEmpty()) {
            throw new BadRequestException("Face capture image cannot be empty");
        }
        try {
            String cleaned = base64Image;
            if (cleaned.contains(",")) {
                cleaned = cleaned.substring(cleaned.indexOf(",") + 1);
            }
            return Base64.getDecoder().decode(cleaned.trim());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Invalid Base64 encoded image data");
        }
    }

    private AttendanceResponseDto mapToDto(AttendanceRecord record) {
        AttendanceResponseDto dto = new AttendanceResponseDto();
        dto.setId(record.getId());
        dto.setSessionId(record.getSession().getId());
        dto.setSessionName(record.getSession().getName());
        dto.setStaffProfileId(record.getStaffProfile().getId());
        dto.setStaffCode(record.getStaffProfile().getStaffCode());
        dto.setStaffName(record.getStaffProfile().getFullName());
        dto.setDepartment(record.getStaffProfile().getDepartment());
        dto.setDesignation(record.getStaffProfile().getDesignation());
        dto.setMarkedAt(record.getMarkedAt());
        dto.setStatus(record.getStatus());
        dto.setDistanceMeters(record.getDistanceMeters());
        dto.setConfidenceScore(record.getConfidenceScore());
        dto.setVerificationMethod(record.getVerificationMethod());
        dto.setCorrected(record.isCorrected());
        dto.setCorrectedByName(record.getCorrectedBy() != null ? record.getCorrectedBy().getUsername() : null);
        dto.setCorrectionReason(record.getCorrectionReason());
        dto.setCorrectedAt(record.getCorrectedAt());
        dto.setCheckOutAt(record.getCheckOutAt());
        dto.setWorkedMinutes(record.getWorkedMinutes());
        dto.setLate(record.isLate());
        dto.setLateMinutes(record.getLateMinutes());
        dto.setEarlyLeave(record.isEarlyLeave());
        dto.setEarlyLeaveMinutes(record.getEarlyLeaveMinutes());
        dto.setHalfDay(record.isHalfDay());
        dto.setVerificationSessionId(record.getVerificationSessionId());
        return dto;
    }
}

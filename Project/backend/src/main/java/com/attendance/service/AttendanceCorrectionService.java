package com.attendance.service;

import com.attendance.entity.*;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.ConflictException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AttendanceCorrectionService {
    private final AttendanceCorrectionRepository correctionRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final AuditLogRepository auditLogRepository;

    public AttendanceCorrectionService(
            AttendanceCorrectionRepository correctionRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            StaffProfileRepository staffProfileRepository,
            AuditLogRepository auditLogRepository) {
        this.correctionRepository = correctionRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public Map<String, Object> submitCorrectionRequest(
            Long staffProfileId,
            Long attendanceRecordId,
            AttendanceStatus requestedStatus,
            OffsetDateTime requestedCheckInAt,
            OffsetDateTime requestedCheckOutAt,
            String reason,
            User requester) {
        AttendanceRecord record = attendanceRecordRepository.findById(attendanceRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found: " + attendanceRecordId));
        if (!record.getStaffProfile().getId().equals(staffProfileId)) {
            throw new BadRequestException("You can only request corrections for your own attendance records.");
        }
        StaffProfile staff = staffProfileRepository.findById(staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found: " + staffProfileId));

        AttendanceCorrection corr = new AttendanceCorrection();
        corr.setAttendanceRecord(record);
        corr.setStaffProfile(staff);
        corr.setRequestedBy(requester);
        corr.setPreviousStatus(record.getStatus());
        corr.setRequestedStatus(requestedStatus);
        corr.setRequestedCheckInAt(requestedCheckInAt);
        corr.setRequestedCheckOutAt(requestedCheckOutAt);
        corr.setReason(reason.trim());
        corr.setApprovalStatus("PENDING");
        corr = correctionRepository.save(corr);

        auditLogRepository.save(new AuditLog(requester, "CORRECTION_REQUESTED", "AttendanceCorrection",
                String.valueOf(corr.getId()),
                String.format("Correction requested for record %d (%s -> %s)", record.getId(), record.getStatus(), requestedStatus), null));

        return mapCorrection(corr);
    }

    @Transactional
    public Map<String, Object> decideCorrection(Long correctionId, boolean approve, String remarks, User reviewer) {
        AttendanceCorrection corr = correctionRepository.findById(correctionId)
                .orElseThrow(() -> new ResourceNotFoundException("Correction request not found: " + correctionId));
        if (!"PENDING".equalsIgnoreCase(corr.getApprovalStatus())) {
            throw new ConflictException("Correction request has already been processed.");
        }

        if (approve) {
            AttendanceRecord rec = corr.getAttendanceRecord();
            rec.setStatus(corr.getRequestedStatus());
            rec.setHalfDay(corr.getRequestedStatus() == AttendanceStatus.HALF_DAY);
            if (corr.getRequestedCheckInAt() != null) {
                rec.setMarkedAt(corr.getRequestedCheckInAt());
            }
            if (corr.getRequestedCheckOutAt() != null) {
                rec.setCheckOutAt(corr.getRequestedCheckOutAt());
            }
            rec.setCorrected(true);
            rec.setCorrectedBy(reviewer);
            rec.setCorrectionReason(corr.getReason());
            rec.setCorrectedAt(OffsetDateTime.now());
            attendanceRecordRepository.save(rec);
        }

        corr.setApprovalStatus(approve ? "APPROVED" : "REJECTED");
        corr.setReviewedBy(reviewer);
        corr.setReviewRemarks(remarks);
        corr.setReviewedAt(OffsetDateTime.now());
        corr = correctionRepository.save(corr);

        auditLogRepository.save(new AuditLog(reviewer, approve ? "CORRECTION_APPROVED" : "CORRECTION_REJECTED",
                "AttendanceCorrection", String.valueOf(corr.getId()),
                "Correction " + corr.getApprovalStatus() + " for record " + corr.getAttendanceRecord().getId(), null));

        return mapCorrection(corr);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getCorrectionsForStaff(Long staffProfileId) {
        return correctionRepository.findByStaffProfileIdOrderByCreatedAtDesc(staffProfileId)
                .stream().map(this::mapCorrection).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllCorrections(String status) {
        List<AttendanceCorrection> list = (status != null && !status.isBlank())
                ? correctionRepository.findByApprovalStatusOrderByCreatedAtDesc(status.trim().toUpperCase())
                : correctionRepository.findAllByOrderByCreatedAtDesc();
        return list.stream().map(this::mapCorrection).toList();
    }

    private Map<String, Object> mapCorrection(AttendanceCorrection c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("attendanceRecordId", c.getAttendanceRecord().getId());
        m.put("sessionName", c.getAttendanceRecord().getSession().getName());
        m.put("staffProfileId", c.getStaffProfile().getId());
        m.put("staffCode", c.getStaffProfile().getStaffCode());
        m.put("staffName", c.getStaffProfile().getFullName());
        m.put("previousStatus", c.getPreviousStatus());
        m.put("requestedStatus", c.getRequestedStatus());
        m.put("requestedCheckInAt", c.getRequestedCheckInAt());
        m.put("requestedCheckOutAt", c.getRequestedCheckOutAt());
        m.put("reason", c.getReason());
        m.put("approvalStatus", c.getApprovalStatus());
        m.put("reviewedByName", c.getReviewedBy() != null ? c.getReviewedBy().getUsername() : null);
        m.put("reviewRemarks", c.getReviewRemarks());
        m.put("reviewedAt", c.getReviewedAt());
        m.put("createdAt", c.getCreatedAt());
        return m;
    }
}

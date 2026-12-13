package com.attendance.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(
    name = "attendance_records",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_session_staff", columnNames = {"session_id", "staff_profile_id"})
    }
)
public class AttendanceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private AttendanceSession session;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;

    @Column(name = "marked_at", nullable = false)
    private OffsetDateTime markedAt = OffsetDateTime.now();

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private AttendanceStatus status = AttendanceStatus.PRESENT;

    @Column(name = "distance_meters")
    private Double distanceMeters;

    @Column(name = "confidence_score")
    private Double confidenceScore;

    @Column(name = "verification_method", nullable = false, length = 50)
    private String verificationMethod = "BIOMETRIC_GEOFENCE";

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "device_info", length = 255)
    private String deviceInfo;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    @Column(name = "is_corrected", nullable = false)
    private boolean corrected = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "corrected_by_user_id")
    private User correctedBy;

    @Column(name = "correction_reason", columnDefinition = "TEXT")
    private String correctionReason;

    @Column(name = "corrected_at")
    private OffsetDateTime correctedAt;

    @Column(name = "check_out_at")
    private OffsetDateTime checkOutAt;

    @Column(name = "check_out_latitude")
    private Double checkOutLatitude;

    @Column(name = "check_out_longitude")
    private Double checkOutLongitude;

    @Column(name = "check_out_distance_meters")
    private Double checkOutDistanceMeters;

    @Column(name = "check_out_confidence_score")
    private Double checkOutConfidenceScore;

    @Column(name = "worked_minutes")
    private Integer workedMinutes;

    @Column(name = "is_late", nullable = false)
    private boolean late = false;

    @Column(name = "late_minutes", nullable = false)
    private int lateMinutes = 0;

    @Column(name = "is_early_leave", nullable = false)
    private boolean earlyLeave = false;

    @Column(name = "early_leave_minutes", nullable = false)
    private int earlyLeaveMinutes = 0;

    @Column(name = "is_half_day", nullable = false)
    private boolean halfDay = false;

    @Column(name = "verification_session_id", length = 64)
    private String verificationSessionId;

    public AttendanceRecord() {}

    public AttendanceRecord(AttendanceSession session, StaffProfile staffProfile, Double distanceMeters,
                            Double confidenceScore, String verificationMethod, String ipAddress, String deviceInfo) {
        this.session = session;
        this.staffProfile = staffProfile;
        this.distanceMeters = distanceMeters;
        this.confidenceScore = confidenceScore;
        this.verificationMethod = verificationMethod;
        this.ipAddress = ipAddress;
        this.deviceInfo = deviceInfo;
        this.status = AttendanceStatus.PRESENT;
        this.markedAt = OffsetDateTime.now();
        this.corrected = false;
    }

    public static AttendanceRecord createDefaultAbsent(AttendanceSession session, StaffProfile staffProfile) {
        AttendanceRecord record = new AttendanceRecord();
        record.setSession(session);
        record.setStaffProfile(staffProfile);
        record.setStatus(AttendanceStatus.ABSENT);
        record.setMarkedAt(session.getStartTime() != null ? session.getStartTime() : OffsetDateTime.now());
        record.setDistanceMeters(null);
        record.setConfidenceScore(null);
        record.setVerificationMethod("SYSTEM_DEFAULT");
        record.setRemarks("Auto-generated absent on session creation");
        record.setCorrected(false);
        return record;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public AttendanceSession getSession() { return session; }
    public void setSession(AttendanceSession session) { this.session = session; }

    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }

    public OffsetDateTime getMarkedAt() { return markedAt; }
    public void setMarkedAt(OffsetDateTime markedAt) { this.markedAt = markedAt; }

    public AttendanceStatus getStatus() { return status; }
    public void setStatus(AttendanceStatus status) { this.status = status; }

    public Double getDistanceMeters() { return distanceMeters; }
    public void setDistanceMeters(Double distanceMeters) { this.distanceMeters = distanceMeters; }

    public Double getConfidenceScore() { return confidenceScore; }
    public void setConfidenceScore(Double confidenceScore) { this.confidenceScore = confidenceScore; }

    public String getVerificationMethod() { return verificationMethod; }
    public void setVerificationMethod(String verificationMethod) { this.verificationMethod = verificationMethod; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }

    public String getDeviceInfo() { return deviceInfo; }
    public void setDeviceInfo(String deviceInfo) { this.deviceInfo = deviceInfo; }

    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }

    public boolean isCorrected() { return corrected; }
    public void setCorrected(boolean corrected) { this.corrected = corrected; }

    public User getCorrectedBy() { return correctedBy; }
    public void setCorrectedBy(User correctedBy) { this.correctedBy = correctedBy; }

    public String getCorrectionReason() { return correctionReason; }
    public void setCorrectionReason(String correctionReason) { this.correctionReason = correctionReason; }

    public OffsetDateTime getCorrectedAt() { return correctedAt; }
    public void setCorrectedAt(OffsetDateTime correctedAt) { this.correctedAt = correctedAt; }

    public OffsetDateTime getCheckOutAt() { return checkOutAt; }
    public void setCheckOutAt(OffsetDateTime checkOutAt) { this.checkOutAt = checkOutAt; }

    public Double getCheckOutLatitude() { return checkOutLatitude; }
    public void setCheckOutLatitude(Double checkOutLatitude) { this.checkOutLatitude = checkOutLatitude; }

    public Double getCheckOutLongitude() { return checkOutLongitude; }
    public void setCheckOutLongitude(Double checkOutLongitude) { this.checkOutLongitude = checkOutLongitude; }

    public Double getCheckOutDistanceMeters() { return checkOutDistanceMeters; }
    public void setCheckOutDistanceMeters(Double checkOutDistanceMeters) { this.checkOutDistanceMeters = checkOutDistanceMeters; }

    public Double getCheckOutConfidenceScore() { return checkOutConfidenceScore; }
    public void setCheckOutConfidenceScore(Double checkOutConfidenceScore) { this.checkOutConfidenceScore = checkOutConfidenceScore; }

    public Integer getWorkedMinutes() { return workedMinutes; }
    public void setWorkedMinutes(Integer workedMinutes) { this.workedMinutes = workedMinutes; }

    public boolean isLate() { return late; }
    public void setLate(boolean late) { this.late = late; }

    public int getLateMinutes() { return lateMinutes; }
    public void setLateMinutes(int lateMinutes) { this.lateMinutes = lateMinutes; }

    public boolean isEarlyLeave() { return earlyLeave; }
    public void setEarlyLeave(boolean earlyLeave) { this.earlyLeave = earlyLeave; }

    public int getEarlyLeaveMinutes() { return earlyLeaveMinutes; }
    public void setEarlyLeaveMinutes(int earlyLeaveMinutes) { this.earlyLeaveMinutes = earlyLeaveMinutes; }

    public boolean isHalfDay() { return halfDay; }
    public void setHalfDay(boolean halfDay) { this.halfDay = halfDay; }

    public String getVerificationSessionId() { return verificationSessionId; }
    public void setVerificationSessionId(String verificationSessionId) { this.verificationSessionId = verificationSessionId; }
}

package com.attendance.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "verification_attempts")
public class VerificationAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private AttendanceSession session;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id")
    private StaffProfile staffProfile;

    @Column(name = "attempted_at", nullable = false)
    private OffsetDateTime attemptedAt = OffsetDateTime.now();

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "distance_meters")
    private Double distanceMeters;

    @Column(name = "confidence_score")
    private Double confidenceScore;

    @Column(name = "client_latitude")
    private Double clientLatitude;

    @Column(name = "client_longitude")
    private Double clientLongitude;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    public VerificationAttempt() {}

    public VerificationAttempt(AttendanceSession session, StaffProfile staffProfile, boolean success,
                               String failureReason, Double distanceMeters, Double confidenceScore,
                               Double clientLatitude, Double clientLongitude, String ipAddress) {
        this.session = session;
        this.staffProfile = staffProfile;
        this.success = success;
        this.failureReason = failureReason;
        this.distanceMeters = distanceMeters;
        this.confidenceScore = confidenceScore;
        this.clientLatitude = clientLatitude;
        this.clientLongitude = clientLongitude;
        this.ipAddress = ipAddress;
        this.attemptedAt = OffsetDateTime.now();
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public AttendanceSession getSession() { return session; }
    public void setSession(AttendanceSession session) { this.session = session; }

    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }

    public OffsetDateTime getAttemptedAt() { return attemptedAt; }
    public void setAttemptedAt(OffsetDateTime attemptedAt) { this.attemptedAt = attemptedAt; }

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }

    public Double getDistanceMeters() { return distanceMeters; }
    public void setDistanceMeters(Double distanceMeters) { this.distanceMeters = distanceMeters; }

    public Double getConfidenceScore() { return confidenceScore; }
    public void setConfidenceScore(Double confidenceScore) { this.confidenceScore = confidenceScore; }

    public Double getClientLatitude() { return clientLatitude; }
    public void setClientLatitude(Double clientLatitude) { this.clientLatitude = clientLatitude; }

    public Double getClientLongitude() { return clientLongitude; }
    public void setClientLongitude(Double clientLongitude) { this.clientLongitude = clientLongitude; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
}

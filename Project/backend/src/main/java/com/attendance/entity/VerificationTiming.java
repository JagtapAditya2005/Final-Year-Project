package com.attendance.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "verification_timings")
public class VerificationTiming {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "verification_session_id", nullable = false, length = 64)
    private String verificationSessionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id")
    private StaffProfile staffProfile;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private AttendanceSession session;

    @Column(name = "request_type", nullable = false, length = 20)
    private String requestType;

    @Column(nullable = false, length = 30)
    private String outcome;

    @Column(name = "camera_capture_ms")
    private Integer cameraCaptureMs;

    @Column(name = "face_detection_ms")
    private Integer faceDetectionMs;

    @Column(name = "liveness_ms")
    private Integer livenessMs;

    @Column(name = "embedding_ms")
    private Integer embeddingMs;

    @Column(name = "matching_ms")
    private Integer matchingMs;

    @Column(name = "geofence_ms")
    private Integer geofenceMs;

    @Column(name = "db_save_ms")
    private Integer dbSaveMs;

    @Column(name = "total_ms", nullable = false)
    private int totalMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    public Long getId() { return id; }
    public String getVerificationSessionId() { return verificationSessionId; }
    public void setVerificationSessionId(String verificationSessionId) { this.verificationSessionId = verificationSessionId; }
    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }
    public AttendanceSession getSession() { return session; }
    public void setSession(AttendanceSession session) { this.session = session; }
    public String getRequestType() { return requestType; }
    public void setRequestType(String requestType) { this.requestType = requestType; }
    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
    public Integer getCameraCaptureMs() { return cameraCaptureMs; }
    public void setCameraCaptureMs(Integer cameraCaptureMs) { this.cameraCaptureMs = cameraCaptureMs; }
    public Integer getFaceDetectionMs() { return faceDetectionMs; }
    public void setFaceDetectionMs(Integer faceDetectionMs) { this.faceDetectionMs = faceDetectionMs; }
    public Integer getLivenessMs() { return livenessMs; }
    public void setLivenessMs(Integer livenessMs) { this.livenessMs = livenessMs; }
    public Integer getEmbeddingMs() { return embeddingMs; }
    public void setEmbeddingMs(Integer embeddingMs) { this.embeddingMs = embeddingMs; }
    public Integer getMatchingMs() { return matchingMs; }
    public void setMatchingMs(Integer matchingMs) { this.matchingMs = matchingMs; }
    public Integer getGeofenceMs() { return geofenceMs; }
    public void setGeofenceMs(Integer geofenceMs) { this.geofenceMs = geofenceMs; }
    public Integer getDbSaveMs() { return dbSaveMs; }
    public void setDbSaveMs(Integer dbSaveMs) { this.dbSaveMs = dbSaveMs; }
    public int getTotalMs() { return totalMs; }
    public void setTotalMs(int totalMs) { this.totalMs = totalMs; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}

package com.attendance.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "biometric_enrollments")
public class BiometricEnrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id", unique = true, nullable = false)
    private StaffProfile staffProfile;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private EnrollmentStatus status = EnrollmentStatus.NOT_ENROLLED;

    @Column(name = "model_version", length = 50)
    private String modelVersion;

    @Column(name = "total_samples")
    private Integer totalSamples = 0;

    @Column(name = "face_reference_hash")
    private String faceReferenceHash;

    @Column(name = "face_embedding_json", columnDefinition = "TEXT")
    private String faceEmbeddingJson;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "enrolled_at")
    private OffsetDateTime enrolledAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    @Column(name = "consent_given", nullable = false)
    private boolean consentGiven = false;

    @Column(name = "consent_timestamp")
    private OffsetDateTime consentTimestamp;

    @Column(name = "consent_version", length = 30)
    private String consentVersion;

    @Column(name = "retention_until")
    private OffsetDateTime retentionUntil;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    public BiometricEnrollment() {}

    public BiometricEnrollment(StaffProfile staffProfile, EnrollmentStatus status, String modelVersion, Integer totalSamples) {
        this.staffProfile = staffProfile;
        this.status = status;
        this.modelVersion = modelVersion;
        this.totalSamples = totalSamples;
        this.updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }

    public EnrollmentStatus getStatus() { return status; }
    public void setStatus(EnrollmentStatus status) { this.status = status; }

    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }

    public Integer getTotalSamples() { return totalSamples; }
    public void setTotalSamples(Integer totalSamples) { this.totalSamples = totalSamples; }

    public String getFaceReferenceHash() { return faceReferenceHash; }
    public void setFaceReferenceHash(String faceReferenceHash) { this.faceReferenceHash = faceReferenceHash; }

    public String getFaceEmbeddingJson() { return faceEmbeddingJson; }
    public void setFaceEmbeddingJson(String faceEmbeddingJson) { this.faceEmbeddingJson = faceEmbeddingJson; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public OffsetDateTime getEnrolledAt() { return enrolledAt; }
    public void setEnrolledAt(OffsetDateTime enrolledAt) { this.enrolledAt = enrolledAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }

    public boolean isConsentGiven() { return consentGiven; }
    public void setConsentGiven(boolean consentGiven) { this.consentGiven = consentGiven; }

    public OffsetDateTime getConsentTimestamp() { return consentTimestamp; }
    public void setConsentTimestamp(OffsetDateTime consentTimestamp) { this.consentTimestamp = consentTimestamp; }

    public String getConsentVersion() { return consentVersion; }
    public void setConsentVersion(String consentVersion) { this.consentVersion = consentVersion; }

    public OffsetDateTime getRetentionUntil() { return retentionUntil; }
    public void setRetentionUntil(OffsetDateTime retentionUntil) { this.retentionUntil = retentionUntil; }

    public OffsetDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(OffsetDateTime deletedAt) { this.deletedAt = deletedAt; }
}

package com.attendance.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "face_templates")
public class FaceTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;

    @Column(name = "template_label", nullable = false, length = 50)
    private String templateLabel = "PRIMARY";

    @Column(name = "image_filename", length = 255)
    private String imageFilename;

    @Column(name = "embedding_json", nullable = false, columnDefinition = "TEXT")
    private String embeddingJson;

    @Column(name = "quality_score")
    private Double qualityScore;

    @Column(name = "model_version", nullable = false, length = 50)
    private String modelVersion = "facenet-vggface2-v2";

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    public FaceTemplate() {}
    public FaceTemplate(StaffProfile staffProfile, String templateLabel, String embeddingJson, Double qualityScore, String modelVersion) {
        this(staffProfile, templateLabel, null, embeddingJson, qualityScore, modelVersion);
    }

    public FaceTemplate(StaffProfile staffProfile, String templateLabel, String imageFilename, String embeddingJson, Double qualityScore, String modelVersion) {
        this.staffProfile = staffProfile;
        this.templateLabel = templateLabel;
        this.imageFilename = imageFilename;
        this.embeddingJson = embeddingJson;
        this.qualityScore = qualityScore;
        this.modelVersion = modelVersion;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }
    public String getTemplateLabel() { return templateLabel; }
    public void setTemplateLabel(String templateLabel) { this.templateLabel = templateLabel; }
    public String getImageFilename() { return imageFilename; }
    public void setImageFilename(String imageFilename) { this.imageFilename = imageFilename; }
    public String getEmbeddingJson() { return embeddingJson; }
    public void setEmbeddingJson(String embeddingJson) { this.embeddingJson = embeddingJson; }
    public Double getQualityScore() { return qualityScore; }
    public void setQualityScore(Double qualityScore) { this.qualityScore = qualityScore; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}

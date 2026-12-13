package com.attendance.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "attendance_sessions")
public class AttendanceSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "start_time", nullable = false)
    private OffsetDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private OffsetDateTime endTime;

    @Column(name = "center_latitude", nullable = false)
    private Double centerLatitude;

    @Column(name = "center_longitude", nullable = false)
    private Double centerLongitude;

    @Column(name = "center_accuracy_meters")
    private Double centerAccuracyMeters;

    @Column(name = "location_captured_at")
    private OffsetDateTime locationCapturedAt;

    @Column(name = "permitted_radius_meters", nullable = false)
    private Double permittedRadiusMeters;

    @Column(name = "department", length = 100)
    private String department;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SessionStatus status = SessionStatus.ACTIVE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    public AttendanceSession() {}

    public AttendanceSession(String name, String description, OffsetDateTime startTime, OffsetDateTime endTime,
                             Double centerLatitude, Double centerLongitude, Double permittedRadiusMeters,
                             SessionStatus status, User createdBy) {
        this(name, description, null, startTime, endTime, centerLatitude, centerLongitude, permittedRadiusMeters, status, createdBy);
    }

    public AttendanceSession(String name, String description, String department, OffsetDateTime startTime, OffsetDateTime endTime,
                             Double centerLatitude, Double centerLongitude, Double permittedRadiusMeters,
                             SessionStatus status, User createdBy) {
        this.name = name;
        this.description = description;
        this.department = department;
        this.startTime = startTime;
        this.endTime = endTime;
        this.centerLatitude = centerLatitude;
        this.centerLongitude = centerLongitude;
        this.permittedRadiusMeters = permittedRadiusMeters;
        this.status = status;
        this.createdBy = createdBy;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean isCurrentlyActive() {
        if (this.status != SessionStatus.ACTIVE) return false;
        OffsetDateTime now = OffsetDateTime.now();
        return !now.isBefore(startTime) && !now.isAfter(endTime);
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public OffsetDateTime getStartTime() { return startTime; }
    public void setStartTime(OffsetDateTime startTime) { this.startTime = startTime; }

    public OffsetDateTime getEndTime() { return endTime; }
    public void setEndTime(OffsetDateTime endTime) { this.endTime = endTime; }

    public Double getCenterLatitude() { return centerLatitude; }
    public void setCenterLatitude(Double centerLatitude) { this.centerLatitude = centerLatitude; }

    public Double getCenterLongitude() { return centerLongitude; }
    public void setCenterLongitude(Double centerLongitude) { this.centerLongitude = centerLongitude; }

    public Double getCenterAccuracyMeters() { return centerAccuracyMeters; }
    public void setCenterAccuracyMeters(Double centerAccuracyMeters) { this.centerAccuracyMeters = centerAccuracyMeters; }

    public OffsetDateTime getLocationCapturedAt() { return locationCapturedAt; }
    public void setLocationCapturedAt(OffsetDateTime locationCapturedAt) { this.locationCapturedAt = locationCapturedAt; }

    public Double getPermittedRadiusMeters() { return permittedRadiusMeters; }
    public void setPermittedRadiusMeters(Double permittedRadiusMeters) { this.permittedRadiusMeters = permittedRadiusMeters; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public SessionStatus getStatus() { return status; }
    public void setStatus(SessionStatus status) { this.status = status; }

    public User getCreatedBy() { return createdBy; }
    public void setCreatedBy(User createdBy) { this.createdBy = createdBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}

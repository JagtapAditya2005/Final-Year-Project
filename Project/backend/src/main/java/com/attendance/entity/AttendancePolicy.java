package com.attendance.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;

@Entity
@Table(name = "attendance_policies")
public class AttendancePolicy {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "policy_name", nullable = false, unique = true, length = 80)
    private String policyName = "DEFAULT_CAMPUS_POLICY";

    @Column(name = "shift_start_time", nullable = false)
    private LocalTime shiftStartTime = LocalTime.of(9, 30);

    @Column(name = "shift_end_time", nullable = false)
    private LocalTime shiftEndTime = LocalTime.of(17, 30);

    @Column(name = "grace_minutes", nullable = false)
    private int graceMinutes = 15;

    @Column(name = "early_leave_grace_minutes", nullable = false)
    private int earlyLeaveGraceMinutes = 15;

    @Column(name = "half_day_threshold_minutes", nullable = false)
    private int halfDayThresholdMinutes = 240;

    @Column(name = "full_day_min_minutes", nullable = false)
    private int fullDayMinMinutes = 420;

    @Column(name = "default_geofence_radius_meters", nullable = false)
    private double defaultGeofenceRadiusMeters = 200.0;

    @Column(name = "max_gps_accuracy_meters", nullable = false)
    private double maxGpsAccuracyMeters = 50.0;

    @Column(name = "max_location_age_seconds", nullable = false)
    private int maxLocationAgeSeconds = 120;

    @Column(name = "gps_acquisition_timeout_ms", nullable = false)
    private int gpsAcquisitionTimeoutMs = 4000;

    @Column(name = "gps_sample_count", nullable = false)
    private int gpsSampleCount = 4;

    @Column(name = "min_location_stability_meters", nullable = false)
    private double minLocationStabilityMeters = 35.0;

    @Column(name = "max_location_retries", nullable = false)
    private int maxLocationRetries = 3;

    @Column(name = "liveness_min_score", nullable = false)
    private double livenessMinScore = 0.50;

    @Column(name = "face_match_threshold", nullable = false)
    private double faceMatchThreshold = 0.65;

    @Column(name = "working_days_per_month", nullable = false)
    private int workingDaysPerMonth = 26;

    @Column(name = "late_grace_count_per_month", nullable = false)
    private int lateGraceCountPerMonth = 3;

    @Column(name = "late_deduction_per_instance", nullable = false, precision = 12, scale = 2)
    private BigDecimal lateDeductionPerInstance = new BigDecimal("100.00");

    @Column(name = "half_day_deduction_factor", nullable = false, precision = 5, scale = 2)
    private BigDecimal halfDayDeductionFactor = new BigDecimal("0.50");

    @Column(name = "unpaid_absent_deduction_factor", nullable = false, precision = 5, scale = 2)
    private BigDecimal unpaidAbsentDeductionFactor = new BigDecimal("1.00");

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "updated_by_user_id")
    private Long updatedByUserId;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = OffsetDateTime.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPolicyName() { return policyName; }
    public void setPolicyName(String policyName) { this.policyName = policyName; }
    public LocalTime getShiftStartTime() { return shiftStartTime; }
    public void setShiftStartTime(LocalTime shiftStartTime) { this.shiftStartTime = shiftStartTime; }
    public LocalTime getShiftEndTime() { return shiftEndTime; }
    public void setShiftEndTime(LocalTime shiftEndTime) { this.shiftEndTime = shiftEndTime; }
    public int getGraceMinutes() { return graceMinutes; }
    public void setGraceMinutes(int graceMinutes) { this.graceMinutes = graceMinutes; }
    public int getEarlyLeaveGraceMinutes() { return earlyLeaveGraceMinutes; }
    public void setEarlyLeaveGraceMinutes(int earlyLeaveGraceMinutes) { this.earlyLeaveGraceMinutes = earlyLeaveGraceMinutes; }
    public int getHalfDayThresholdMinutes() { return halfDayThresholdMinutes; }
    public void setHalfDayThresholdMinutes(int halfDayThresholdMinutes) { this.halfDayThresholdMinutes = halfDayThresholdMinutes; }
    public int getFullDayMinMinutes() { return fullDayMinMinutes; }
    public void setFullDayMinMinutes(int fullDayMinMinutes) { this.fullDayMinMinutes = fullDayMinMinutes; }
    public double getDefaultGeofenceRadiusMeters() { return defaultGeofenceRadiusMeters; }
    public void setDefaultGeofenceRadiusMeters(double defaultGeofenceRadiusMeters) { this.defaultGeofenceRadiusMeters = defaultGeofenceRadiusMeters; }
    public double getMaxGpsAccuracyMeters() { return maxGpsAccuracyMeters; }
    public void setMaxGpsAccuracyMeters(double maxGpsAccuracyMeters) { this.maxGpsAccuracyMeters = maxGpsAccuracyMeters; }
    public int getMaxLocationAgeSeconds() { return maxLocationAgeSeconds; }
    public void setMaxLocationAgeSeconds(int maxLocationAgeSeconds) { this.maxLocationAgeSeconds = maxLocationAgeSeconds; }
    public int getGpsAcquisitionTimeoutMs() { return gpsAcquisitionTimeoutMs; }
    public void setGpsAcquisitionTimeoutMs(int gpsAcquisitionTimeoutMs) { this.gpsAcquisitionTimeoutMs = gpsAcquisitionTimeoutMs; }
    public int getGpsSampleCount() { return gpsSampleCount; }
    public void setGpsSampleCount(int gpsSampleCount) { this.gpsSampleCount = gpsSampleCount; }
    public double getMinLocationStabilityMeters() { return minLocationStabilityMeters; }
    public void setMinLocationStabilityMeters(double minLocationStabilityMeters) { this.minLocationStabilityMeters = minLocationStabilityMeters; }
    public int getMaxLocationRetries() { return maxLocationRetries; }
    public void setMaxLocationRetries(int maxLocationRetries) { this.maxLocationRetries = maxLocationRetries; }
    public double getLivenessMinScore() { return livenessMinScore; }
    public void setLivenessMinScore(double livenessMinScore) { this.livenessMinScore = livenessMinScore; }
    public double getFaceMatchThreshold() { return faceMatchThreshold; }
    public void setFaceMatchThreshold(double faceMatchThreshold) { this.faceMatchThreshold = faceMatchThreshold; }
    public int getWorkingDaysPerMonth() { return workingDaysPerMonth; }
    public void setWorkingDaysPerMonth(int workingDaysPerMonth) { this.workingDaysPerMonth = workingDaysPerMonth; }
    public int getLateGraceCountPerMonth() { return lateGraceCountPerMonth; }
    public void setLateGraceCountPerMonth(int lateGraceCountPerMonth) { this.lateGraceCountPerMonth = lateGraceCountPerMonth; }
    public BigDecimal getLateDeductionPerInstance() { return lateDeductionPerInstance; }
    public void setLateDeductionPerInstance(BigDecimal lateDeductionPerInstance) { this.lateDeductionPerInstance = lateDeductionPerInstance; }
    public BigDecimal getHalfDayDeductionFactor() { return halfDayDeductionFactor; }
    public void setHalfDayDeductionFactor(BigDecimal halfDayDeductionFactor) { this.halfDayDeductionFactor = halfDayDeductionFactor; }
    public BigDecimal getUnpaidAbsentDeductionFactor() { return unpaidAbsentDeductionFactor; }
    public void setUnpaidAbsentDeductionFactor(BigDecimal unpaidAbsentDeductionFactor) { this.unpaidAbsentDeductionFactor = unpaidAbsentDeductionFactor; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Long getUpdatedByUserId() { return updatedByUserId; }
    public void setUpdatedByUserId(Long updatedByUserId) { this.updatedByUserId = updatedByUserId; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}

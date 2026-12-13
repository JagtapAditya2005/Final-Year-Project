package com.attendance.dto;

import com.attendance.entity.AttendanceStatus;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;

public class AttendanceDtos {

    public static class MarkAttendanceRequest {
        @NotNull(message = "Session ID is required")
        private Long sessionId;

        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0")
        @DecimalMax(value = "90.0")
        private Double latitude;

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0")
        @DecimalMax(value = "180.0")
        private Double longitude;

        private Double accuracyMeters;

        @NotBlank(message = "Face capture image (Base64) is required")
        private String imageBase64;

        private String challengeNonce;
        private String deviceInfo;

        public MarkAttendanceRequest() {}

        public Long getSessionId() { return sessionId; }
        public void setSessionId(Long sessionId) { this.sessionId = sessionId; }

        public Double getLatitude() { return latitude; }
        public void setLatitude(Double latitude) { this.latitude = latitude; }

        public Double getLongitude() { return longitude; }
        public void setLongitude(Double longitude) { this.longitude = longitude; }

        public Double getAccuracyMeters() { return accuracyMeters; }
        public void setAccuracyMeters(Double accuracyMeters) { this.accuracyMeters = accuracyMeters; }

        public String getImageBase64() { return imageBase64; }
        public void setImageBase64(String imageBase64) { this.imageBase64 = imageBase64; }

        public String getChallengeNonce() { return challengeNonce; }
        public void setChallengeNonce(String challengeNonce) { this.challengeNonce = challengeNonce; }

        public String getDeviceInfo() { return deviceInfo; }
        public void setDeviceInfo(String deviceInfo) { this.deviceInfo = deviceInfo; }
    }

    public static class AttendanceResponseDto {
        private Long id;
        private Long sessionId;
        private String sessionName;
        private Long staffProfileId;
        private String staffCode;
        private String staffName;
        private String department;
        private String designation;
        private OffsetDateTime markedAt;
        private AttendanceStatus status;
        private Double distanceMeters;
        private Double confidenceScore;
        private String verificationMethod;
        private boolean isCorrected;
        private String correctedByName;
        private String correctionReason;
        private OffsetDateTime correctedAt;
        private OffsetDateTime checkOutAt;
        private Integer workedMinutes;
        private boolean late;
        private int lateMinutes;
        private boolean earlyLeave;
        private int earlyLeaveMinutes;
        private boolean halfDay;
        private String verificationSessionId;

        public AttendanceResponseDto() {}

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public Long getSessionId() { return sessionId; }
        public void setSessionId(Long sessionId) { this.sessionId = sessionId; }

        public String getSessionName() { return sessionName; }
        public void setSessionName(String sessionName) { this.sessionName = sessionName; }

        public Long getStaffProfileId() { return staffProfileId; }
        public void setStaffProfileId(Long staffProfileId) { this.staffProfileId = staffProfileId; }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

        public String getDesignation() { return designation; }
        public void setDesignation(String designation) { this.designation = designation; }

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

        public boolean isCorrected() { return isCorrected; }
        public void setCorrected(boolean corrected) { isCorrected = corrected; }

        public String getCorrectedByName() { return correctedByName; }
        public void setCorrectedByName(String correctedByName) { this.correctedByName = correctedByName; }

        public String getCorrectionReason() { return correctionReason; }
        public void setCorrectionReason(String correctionReason) { this.correctionReason = correctionReason; }

        public OffsetDateTime getCorrectedAt() { return correctedAt; }
        public void setCorrectedAt(OffsetDateTime correctedAt) { this.correctedAt = correctedAt; }

        public OffsetDateTime getCheckOutAt() { return checkOutAt; }
        public void setCheckOutAt(OffsetDateTime checkOutAt) { this.checkOutAt = checkOutAt; }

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

    public static class ManualCorrectionRequest {
        @NotNull(message = "Target status is required")
        private AttendanceStatus status;

        @NotBlank(message = "Reason for manual correction is required")
        @Size(min = 5, max = 500, message = "Reason must be between 5 and 500 characters")
        private String reason;

        public ManualCorrectionRequest() {}
        public ManualCorrectionRequest(AttendanceStatus status, String reason) {
            this.status = status;
            this.reason = reason;
        }

        public AttendanceStatus getStatus() { return status; }
        public void setStatus(AttendanceStatus status) { this.status = status; }

        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    public static class VerificationAttemptDto {
        private Long id;
        private Long sessionId;
        private String sessionName;
        private Long staffProfileId;
        private String staffCode;
        private String staffName;
        private String department;
        private OffsetDateTime attemptedAt;
        private boolean success;
        private String failureReason;
        private Double distanceMeters;
        private Double confidenceScore;
        private String ipAddress;

        public VerificationAttemptDto() {}

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public Long getSessionId() { return sessionId; }
        public void setSessionId(Long sessionId) { this.sessionId = sessionId; }

        public String getSessionName() { return sessionName; }
        public void setSessionName(String sessionName) { this.sessionName = sessionName; }

        public Long getStaffProfileId() { return staffProfileId; }
        public void setStaffProfileId(Long staffProfileId) { this.staffProfileId = staffProfileId; }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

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

        public String getIpAddress() { return ipAddress; }
        public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    }
}

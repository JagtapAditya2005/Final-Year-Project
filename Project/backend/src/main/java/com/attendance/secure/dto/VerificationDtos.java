package com.attendance.secure.dto;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public class VerificationDtos {

    public static class VerifyLocationRequest {
        @NotNull(message = "Latitude is required")
        private Double lat;

        @NotNull(message = "Longitude is required")
        private Double lng;

        @NotNull(message = "Client timestamp is required")
        private Long clientTimestamp;

        private String requestType = "CHECK_IN"; // CHECK_IN | CHECK_OUT

        public Double getLat() { return lat; }
        public void setLat(Double lat) { this.lat = lat; }

        public Double getLng() { return lng; }
        public void setLng(Double lng) { this.lng = lng; }

        public Long getClientTimestamp() { return clientTimestamp; }
        public void setClientTimestamp(Long clientTimestamp) { this.clientTimestamp = clientTimestamp; }

        public String getRequestType() { return requestType; }
        public void setRequestType(String requestType) { this.requestType = requestType; }
    }

    public static class VerifyLocationResponse {
        private boolean verified;
        private String locationToken;
        private double distanceMeters;
        private double permittedRadiusMeters;
        private boolean distanceCheckPassed;
        private Long locationTimestampMs;
        private Long locationAgeMs;
        private OffsetDateTime expiresAt;
        private String message;

        public VerifyLocationResponse() {}

        public VerifyLocationResponse(boolean verified, String locationToken, double distanceMeters,
                                      double permittedRadiusMeters, OffsetDateTime expiresAt, String message) {
            this.verified = verified;
            this.locationToken = locationToken;
            this.distanceMeters = distanceMeters;
            this.permittedRadiusMeters = permittedRadiusMeters;
            this.expiresAt = expiresAt;
            this.message = message;
        }

        public boolean isVerified() { return verified; }
        public void setVerified(boolean verified) { this.verified = verified; }

        public String getLocationToken() { return locationToken; }
        public void setLocationToken(String locationToken) { this.locationToken = locationToken; }

        public double getDistanceMeters() { return distanceMeters; }
        public void setDistanceMeters(double distanceMeters) { this.distanceMeters = distanceMeters; }

        public double getPermittedRadiusMeters() { return permittedRadiusMeters; }
        public void setPermittedRadiusMeters(double permittedRadiusMeters) { this.permittedRadiusMeters = permittedRadiusMeters; }

        public boolean isDistanceCheckPassed() { return distanceCheckPassed; }
        public void setDistanceCheckPassed(boolean distanceCheckPassed) { this.distanceCheckPassed = distanceCheckPassed; }

        public Long getLocationTimestampMs() { return locationTimestampMs; }
        public void setLocationTimestampMs(Long locationTimestampMs) { this.locationTimestampMs = locationTimestampMs; }

        public Long getLocationAgeMs() { return locationAgeMs; }
        public void setLocationAgeMs(Long locationAgeMs) { this.locationAgeMs = locationAgeMs; }

        public OffsetDateTime getExpiresAt() { return expiresAt; }
        public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }

    public static class SecureVerifyFaceResponse {
        private boolean verified;
        private boolean livenessPassed;
        private String antispoofStatus;
        private Map<String, Object> antispoofDetails;
        private Double livenessScore;
        private Double matchScore;
        private String matchMethod;
        private Long attendanceId;
        private Long sessionId;
        private String staffCode;
        private String staffName;
        private Double distanceMeters;
        private OffsetDateTime markedAt;
        private OffsetDateTime checkOutAt;
        private Integer workedMinutes;
        private boolean late;
        private int lateMinutes;
        private boolean earlyLeave;
        private int earlyLeaveMinutes;
        private boolean halfDay;
        private String requestType;
        private String verificationStatus;
        private String verificationSessionId;
        private Map<String, Integer> timingsMs;
        private Map<String, Object> livenessChecks;
        private String message;

        public boolean isVerified() { return verified; }
        public void setVerified(boolean verified) { this.verified = verified; }

        public boolean isLivenessPassed() { return livenessPassed; }
        public void setLivenessPassed(boolean livenessPassed) { this.livenessPassed = livenessPassed; }

        public String getAntispoofStatus() { return antispoofStatus; }
        public void setAntispoofStatus(String antispoofStatus) { this.antispoofStatus = antispoofStatus; }

        public Map<String, Object> getAntispoofDetails() { return antispoofDetails; }
        public void setAntispoofDetails(Map<String, Object> antispoofDetails) { this.antispoofDetails = antispoofDetails; }

        public Double getLivenessScore() { return livenessScore; }
        public void setLivenessScore(Double livenessScore) { this.livenessScore = livenessScore; }

        public Double getMatchScore() { return matchScore; }
        public void setMatchScore(Double matchScore) { this.matchScore = matchScore; }

        public String getMatchMethod() { return matchMethod; }
        public void setMatchMethod(String matchMethod) { this.matchMethod = matchMethod; }

        public Long getAttendanceId() { return attendanceId; }
        public void setAttendanceId(Long attendanceId) { this.attendanceId = attendanceId; }

        public Long getSessionId() { return sessionId; }
        public void setSessionId(Long sessionId) { this.sessionId = sessionId; }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public Double getDistanceMeters() { return distanceMeters; }
        public void setDistanceMeters(Double distanceMeters) { this.distanceMeters = distanceMeters; }

        public OffsetDateTime getMarkedAt() { return markedAt; }
        public void setMarkedAt(OffsetDateTime markedAt) { this.markedAt = markedAt; }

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

        public String getRequestType() { return requestType; }
        public void setRequestType(String requestType) { this.requestType = requestType; }

        public String getVerificationStatus() { return verificationStatus; }
        public void setVerificationStatus(String verificationStatus) { this.verificationStatus = verificationStatus; }

        public String getVerificationSessionId() { return verificationSessionId; }
        public void setVerificationSessionId(String verificationSessionId) { this.verificationSessionId = verificationSessionId; }

        public Map<String, Integer> getTimingsMs() { return timingsMs; }
        public void setTimingsMs(Map<String, Integer> timingsMs) { this.timingsMs = timingsMs; }

        public Map<String, Object> getLivenessChecks() { return livenessChecks; }
        public void setLivenessChecks(Map<String, Object> livenessChecks) { this.livenessChecks = livenessChecks; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }
}


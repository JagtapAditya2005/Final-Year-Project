package com.attendance.dto;

import com.attendance.entity.SessionStatus;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;

public class SessionDtos {

    public static class CreateSessionRequest {
        @NotBlank(message = "Session name is required")
        @Size(max = 150)
        private String name;

        private String description;

        @NotNull(message = "Start time is required")
        private OffsetDateTime startTime;

        @NotNull(message = "End time is required")
        private OffsetDateTime endTime;

        @NotNull(message = "Center latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        private Double centerLatitude;

        @NotNull(message = "Center longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        private Double centerLongitude;

        @DecimalMin(value = "0.01", message = "GPS accuracy must be positive")
        private Double centerAccuracyMeters;

        private OffsetDateTime locationCapturedAt;

        private boolean acknowledgeLowAccuracy = false;

        @NotNull(message = "Permitted radius is required")
        @DecimalMin(value = "5.0", message = "Permitted radius must be at least 5 meters")
        @DecimalMax(value = "100000.0", message = "Permitted radius cannot exceed 100,000 meters")
        private Double permittedRadiusMeters = 200.0;

        @Size(max = 100)
        private String department;

        public CreateSessionRequest() {}

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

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

        public boolean isAcknowledgeLowAccuracy() { return acknowledgeLowAccuracy; }
        public void setAcknowledgeLowAccuracy(boolean acknowledgeLowAccuracy) { this.acknowledgeLowAccuracy = acknowledgeLowAccuracy; }

        public Double getPermittedRadiusMeters() { return permittedRadiusMeters; }
        public void setPermittedRadiusMeters(Double permittedRadiusMeters) { this.permittedRadiusMeters = permittedRadiusMeters; }
    }

    public static class SessionResponseDto {
        private Long id;
        private String name;
        private String description;
        private OffsetDateTime startTime;
        private OffsetDateTime endTime;
        private Double centerLatitude;
        private Double centerLongitude;
        private Double centerAccuracyMeters;
        private OffsetDateTime locationCapturedAt;
        private boolean accuracyWarning;
        private Double permittedRadiusMeters;
        private String department;
        private SessionStatus status;
        private String createdByName;
        private long attendeesCount;
        private boolean isCurrentlyActive;
        private OffsetDateTime createdAt;

        public SessionResponseDto() {}

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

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

        public boolean isAccuracyWarning() { return accuracyWarning; }
        public void setAccuracyWarning(boolean accuracyWarning) { this.accuracyWarning = accuracyWarning; }

        public Double getPermittedRadiusMeters() { return permittedRadiusMeters; }
        public void setPermittedRadiusMeters(Double permittedRadiusMeters) { this.permittedRadiusMeters = permittedRadiusMeters; }

        public SessionStatus getStatus() { return status; }
        public void setStatus(SessionStatus status) { this.status = status; }

        public String getCreatedByName() { return createdByName; }
        public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }

        public long getAttendeesCount() { return attendeesCount; }
        public void setAttendeesCount(long attendeesCount) { this.attendeesCount = attendeesCount; }

        public boolean isCurrentlyActive() { return isCurrentlyActive; }
        public void setCurrentlyActive(boolean currentlyActive) { isCurrentlyActive = currentlyActive; }

        public OffsetDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    }
}

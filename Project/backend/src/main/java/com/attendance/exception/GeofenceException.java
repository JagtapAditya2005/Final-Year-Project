package com.attendance.exception;

public class GeofenceException extends RuntimeException {
    private final double distanceMeters;
    private final double permittedRadiusMeters;
    private final boolean distanceCheckPassed;
    private final Long locationAgeMs;

    public GeofenceException(String message, double distanceMeters, double permittedRadiusMeters) {
        this(message, distanceMeters, permittedRadiusMeters, distanceMeters <= permittedRadiusMeters, null);
    }

    public GeofenceException(
            String message,
            double distanceMeters,
            double permittedRadiusMeters,
            boolean distanceCheckPassed,
            Long locationAgeMs) {
        super(message);
        this.distanceMeters = distanceMeters;
        this.permittedRadiusMeters = permittedRadiusMeters;
        this.distanceCheckPassed = distanceCheckPassed;
        this.locationAgeMs = locationAgeMs;
    }

    public double getDistanceMeters() { return distanceMeters; }
    public double getPermittedRadiusMeters() { return permittedRadiusMeters; }
    public boolean isDistanceCheckPassed() { return distanceCheckPassed; }
    public Long getLocationAgeMs() { return locationAgeMs; }
}

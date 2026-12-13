package com.attendance.secure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.secure-attendance")
public class SecureAttendanceProperties {

    private boolean enabled = false;
    private String faceServiceUrl = "http://127.0.0.1:8001";
    private String faceServiceApiKey = "";
    private int timeoutMs = 120000;
    private long locationTokenTtlSeconds = 180;
    private long challengeTtlSeconds = 120;
    private double matchThreshold = 0.65;
    private long maxTimestampSkewSeconds = 120;
    private long maxFutureSkewSeconds = 5;
    private double maxAccuracyMeters = 50.0;
    private double maxPlausibleAccuracyMeters = 50000.0;
    private int maxLocationVerifyRequestsPerMinute = 20;
    private double maxJumpSpeedMps = 100.0;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getFaceServiceUrl() { return faceServiceUrl; }
    public void setFaceServiceUrl(String faceServiceUrl) { this.faceServiceUrl = faceServiceUrl; }

    public String getFaceServiceApiKey() { return faceServiceApiKey; }
    public void setFaceServiceApiKey(String faceServiceApiKey) { this.faceServiceApiKey = faceServiceApiKey; }

    public int getTimeoutMs() { return timeoutMs; }
    public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }

    public long getLocationTokenTtlSeconds() { return locationTokenTtlSeconds; }
    public void setLocationTokenTtlSeconds(long locationTokenTtlSeconds) { this.locationTokenTtlSeconds = locationTokenTtlSeconds; }

    public long getChallengeTtlSeconds() { return challengeTtlSeconds; }
    public void setChallengeTtlSeconds(long challengeTtlSeconds) { this.challengeTtlSeconds = challengeTtlSeconds; }

    public double getMatchThreshold() { return matchThreshold; }
    public void setMatchThreshold(double matchThreshold) { this.matchThreshold = matchThreshold; }

    public long getMaxTimestampSkewSeconds() { return maxTimestampSkewSeconds; }
    public void setMaxTimestampSkewSeconds(long maxTimestampSkewSeconds) { this.maxTimestampSkewSeconds = maxTimestampSkewSeconds; }

    public long getMaxFutureSkewSeconds() { return maxFutureSkewSeconds; }
    public void setMaxFutureSkewSeconds(long maxFutureSkewSeconds) { this.maxFutureSkewSeconds = maxFutureSkewSeconds; }

    public double getMaxAccuracyMeters() { return maxAccuracyMeters; }
    public void setMaxAccuracyMeters(double maxAccuracyMeters) { this.maxAccuracyMeters = maxAccuracyMeters; }

    public double getMaxPlausibleAccuracyMeters() { return maxPlausibleAccuracyMeters; }
    public void setMaxPlausibleAccuracyMeters(double maxPlausibleAccuracyMeters) { this.maxPlausibleAccuracyMeters = maxPlausibleAccuracyMeters; }

    public int getMaxLocationVerifyRequestsPerMinute() { return maxLocationVerifyRequestsPerMinute; }
    public void setMaxLocationVerifyRequestsPerMinute(int maxLocationVerifyRequestsPerMinute) { this.maxLocationVerifyRequestsPerMinute = maxLocationVerifyRequestsPerMinute; }

    public double getMaxJumpSpeedMps() { return maxJumpSpeedMps; }
    public void setMaxJumpSpeedMps(double maxJumpSpeedMps) { this.maxJumpSpeedMps = maxJumpSpeedMps; }
}


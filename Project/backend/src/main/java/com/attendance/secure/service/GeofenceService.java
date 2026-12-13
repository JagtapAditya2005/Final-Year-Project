package com.attendance.secure.service;

import com.attendance.common.HaversineDistanceCalculator;
import com.attendance.entity.AttendancePolicy;
import com.attendance.entity.AttendanceSession;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.VerificationAttempt;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.GeofenceException;
import com.attendance.repository.AttendancePolicyRepository;
import com.attendance.repository.VerificationAttemptRepository;
import com.attendance.secure.config.SecureAttendanceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class GeofenceService {

    private static final Logger log = LoggerFactory.getLogger(GeofenceService.class);
    private static final long RATE_LIMIT_WINDOW_MS = 60_000L;
    private static final double MIN_JUMP_DISTANCE_METERS = 500.0;
    private static final long JUMP_LOOKBACK_SECONDS = 300L;

    public record GeofenceValidationResult(
            double distanceMeters,
            double permittedRadiusMeters,
            long locationAgeMs
    ) {}

    private final SecureAttendanceProperties properties;
    private final Map<Long, Deque<Long>> userVerifyTimestamps = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private AttendancePolicyRepository attendancePolicyRepository;

    @Autowired(required = false)
    private VerificationAttemptRepository verificationAttemptRepository;

    public GeofenceService(SecureAttendanceProperties properties) {
        this.properties = properties;
    }

    public int getConfiguredMaxLocationAgeSeconds() {
        if (attendancePolicyRepository != null) {
            return attendancePolicyRepository.findFirstByActiveTrueOrderByIdAsc()
                    .map(AttendancePolicy::getMaxLocationAgeSeconds)
                    .filter(v -> v > 0)
                    .orElse((int) properties.getMaxTimestampSkewSeconds());
        }
        return (int) properties.getMaxTimestampSkewSeconds();
    }

    public void checkRateLimit(Long userId) {
        if (userId == null) return;
        int limit = Math.max(1, properties.getMaxLocationVerifyRequestsPerMinute());
        long nowMs = System.currentTimeMillis();
        Deque<Long> history = userVerifyTimestamps.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (history) {
            while (!history.isEmpty() && (nowMs - history.peekFirst()) > RATE_LIMIT_WINDOW_MS) {
                history.pollFirst();
            }
            if (history.size() >= limit) {
                throw new BadRequestException("Too many location verification attempts. Please wait a few seconds and retry.");
            }
            history.addLast(nowMs);
        }
    }

    public void checkSuspiciousLocationJump(StaffProfile staff, double lat, double lng) {
        if (staff == null || verificationAttemptRepository == null) return;
        List<VerificationAttempt> recent = verificationAttemptRepository.findByStaffProfileIdOrderByAttemptedAtDesc(staff.getId());
        if (recent == null || recent.isEmpty()) return;

        OffsetDateTime now = OffsetDateTime.now();
        for (VerificationAttempt prev : recent) {
            if (prev.getClientLatitude() == null || prev.getClientLongitude() == null || prev.getAttemptedAt() == null) {
                continue;
            }
            long elapsedSeconds = Duration.between(prev.getAttemptedAt(), now).getSeconds();
            if (elapsedSeconds < 0 || elapsedSeconds > JUMP_LOOKBACK_SECONDS) {
                break;
            }
            double jumpMeters = HaversineDistanceCalculator.calculateDistanceMeters(
                    prev.getClientLatitude(), prev.getClientLongitude(), lat, lng);
            double effectiveSeconds = Math.max(1.0, (double) elapsedSeconds);
            double speedMps = jumpMeters / effectiveSeconds;
            if (jumpMeters >= MIN_JUMP_DISTANCE_METERS && speedMps > properties.getMaxJumpSpeedMps()) {
                log.warn("Suspicious GPS jump detected for staff {}: {}m in {}s ({} m/s)",
                        staff.getStaffCode(), Math.round(jumpMeters), elapsedSeconds, Math.round(speedMps));
                throw new BadRequestException(String.format(
                        "Suspicious GPS location jump detected (%.0fm in %ds). Please wait for a stable GPS reading and retry.",
                        jumpMeters, elapsedSeconds));
            }
            break;
        }
    }

    public double validateLocationWithinSession(
            AttendanceSession session,
            double lat,
            double lng,
            long clientTimestampMs) {
        return validateLocationWithinSessionDetailed(session, lat, lng, clientTimestampMs).distanceMeters();
    }

    public GeofenceValidationResult validateLocationWithinSessionDetailed(
            AttendanceSession session,
            double lat,
            double lng,
            long clientTimestampMs) {

        long nowMs = System.currentTimeMillis();
        if (clientTimestampMs <= 0L) {
            throw new BadRequestException("Invalid GPS timestamp. Please refresh your GPS reading.");
        }

        long ageMs = nowMs - clientTimestampMs;
        long maxFutureSkewMs = Math.max(1L, properties.getMaxFutureSkewSeconds()) * 1000L;
        if (ageMs < -maxFutureSkewMs) {
            throw new BadRequestException("Location timestamp is in the future. Check your device clock and refresh GPS.");
        }

        long maxAgeMs = Math.max(1L, getConfiguredMaxLocationAgeSeconds()) * 1000L;
        if (ageMs > maxAgeMs) {
            throw new BadRequestException(String.format(
                    "GPS Location is stale (%ds old, max %ds). Please refresh GPS.",
                    Math.max(1L, ageMs / 1000L), maxAgeMs / 1000L));
        }

        HaversineDistanceCalculator.validateCoordinates(lat, lng);
        double distanceMeters = HaversineDistanceCalculator.calculateDistanceMeters(
                session.getCenterLatitude(), session.getCenterLongitude(), lat, lng);
        double radiusMeters = session.getPermittedRadiusMeters();

        if (distanceMeters > radiusMeters) {
            String message = String.format(
                    "Outside geofence perimeter. Distance %.1fm exceeds permitted radius %.1fm.",
                    distanceMeters, radiusMeters);
            throw new GeofenceException(
                    message,
                    distanceMeters,
                    radiusMeters,
                    false,
                    Math.max(0L, ageMs)
            );
        }

        return new GeofenceValidationResult(
                distanceMeters,
                radiusMeters,
                Math.max(0L, ageMs)
        );
    }
}

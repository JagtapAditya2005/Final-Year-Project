package com.attendance.secure.service;

import com.attendance.exception.BadRequestException;
import com.attendance.secure.config.SecureAttendanceProperties;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class VerificationTokenService {

    public record LocationTokenPayload(
            Long userId,
            Long sessionId,
            double distanceMeters,
            double lat,
            double lng,
            Instant expiresAt
    ) {}

    private final SecureAttendanceProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, LocationTokenPayload> locationTokens = new ConcurrentHashMap<>();

    public VerificationTokenService(SecureAttendanceProperties properties) {
        this.properties = properties;
    }

    public IssuedLocationToken issueLocationToken(
            Long userId, Long sessionId, double distanceMeters, double lat, double lng) {
        purgeExpired();
        String token = generateToken();
        Instant expiresAt = Instant.now().plusSeconds(properties.getLocationTokenTtlSeconds());
        locationTokens.put(token, new LocationTokenPayload(userId, sessionId, distanceMeters, lat, lng, expiresAt));
        return new IssuedLocationToken(token, OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
    }

    public LocationTokenPayload consumeLocationToken(String token, Long userId, Long sessionId) {
        if (token == null || token.isBlank()) {
            throw new BadRequestException("Missing locationToken. Complete GPS verification first.");
        }
        LocationTokenPayload payload = locationTokens.remove(token);
        if (payload == null) {
            throw new BadRequestException("Invalid or already used locationToken. Please re-verify your location.");
        }
        if (Instant.now().isAfter(payload.expiresAt())) {
            throw new BadRequestException("locationToken has expired. Please re-verify your location.");
        }
        if (!payload.userId().equals(userId) || !payload.sessionId().equals(sessionId)) {
            throw new BadRequestException("locationToken does not match authenticated user or session.");
        }
        return payload;
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        locationTokens.entrySet().removeIf(e -> now.isAfter(e.getValue().expiresAt()));
    }

    private String generateToken() {
        byte[] bytes = new byte[24];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record IssuedLocationToken(String token, OffsetDateTime expiresAt) {}
}


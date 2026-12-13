package com.attendance.service;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter for OTP requests (per IP and per mobile/account).
 */
@Component
public class OtpRateLimiter {

    private static final int MAX_REQUESTS_PER_WINDOW = 5;
    private static final long WINDOW_SECONDS = 900L; // 15 minutes

    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public void checkAndRecord(String key) {
        if (key == null || key.isBlank()) return;
        long now = Instant.now().getEpochSecond();
        long cutoff = now - WINDOW_SECONDS;

        Deque<Long> deque = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst() < cutoff) {
                deque.pollFirst();
            }
            if (deque.size() >= MAX_REQUESTS_PER_WINDOW) {
                throw new RateLimitExceededException(
                        "Too many OTP requests. Please wait a few minutes before trying again.");
            }
            deque.addLast(now);
        }
    }

    public static class RateLimitExceededException extends RuntimeException {
        public RateLimitExceededException(String message) {
            super(message);
        }
    }
}

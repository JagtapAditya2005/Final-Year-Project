package com.attendance.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping({"/", "/health", "/api/v1/health", "/actuator/health"})
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", "UP");
        payload.put("service", "attendance-system-backend");
        payload.put("timestamp", OffsetDateTime.now().toString());
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            payload.put("database", one != null && one == 1 ? "UP" : "UNKNOWN");
        } catch (Exception ex) {
            payload.put("status", "DOWN");
            payload.put("database", "DOWN");
            return ResponseEntity.status(503).body(payload);
        }
        return ResponseEntity.ok(payload);
    }
}

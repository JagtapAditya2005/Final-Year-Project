package com.attendance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.File;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

@SpringBootApplication
@EnableScheduling
public class AttendanceApplication {

    private static final Logger log = LoggerFactory.getLogger(AttendanceApplication.class);

    public static void main(String[] args) {
        loadDotenv();
        normalizeDatasourceUrl();
        SpringApplication.run(AttendanceApplication.class, args);
    }

    /**
     * Converts libpq-style PostgreSQL URLs (e.g. Neon / Render DATABASE_URL:
     * postgresql://user:pass@host/db?sslmode=require) into JDBC URLs transparently.
     */
    static void normalizeDatasourceUrl() {
        String rawUrl = firstNonBlank(
                System.getProperty("SPRING_DATASOURCE_URL"),
                System.getenv("SPRING_DATASOURCE_URL"),
                System.getProperty("DATABASE_URL"),
                System.getenv("DATABASE_URL")
        );
        if (rawUrl == null || rawUrl.startsWith("jdbc:")) {
            return;
        }
        if (!(rawUrl.startsWith("postgres://") || rawUrl.startsWith("postgresql://"))) {
            return;
        }
        try {
            URI uri = URI.create(rawUrl);
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return;
            }
            int port = uri.getPort() > 0 ? uri.getPort() : 5432;
            String path = uri.getPath() != null ? uri.getPath() : "/";
            String query = uri.getRawQuery();
            StringBuilder jdbcUrl = new StringBuilder("jdbc:postgresql://")
                    .append(host)
                    .append(":")
                    .append(port)
                    .append(path);
            if (query != null && !query.isBlank()) {
                String jdbcQuery = query.replace("channel_binding=", "channelBinding=");
                jdbcUrl.append("?").append(jdbcQuery);
                if (host.endsWith(".neon.tech") && !jdbcQuery.contains("sslmode=")) {
                    jdbcUrl.append("&sslmode=require");
                }
            } else if (host.endsWith(".neon.tech")) {
                jdbcUrl.append("?sslmode=require");
            }
            System.setProperty("SPRING_DATASOURCE_URL", jdbcUrl.toString());

            String userInfo = uri.getRawUserInfo();
            if (userInfo != null && !userInfo.isBlank()) {
                String[] parts = userInfo.split(":", 2);
                if (isUnset("SPRING_DATASOURCE_USERNAME") && parts.length >= 1 && !parts[0].isBlank()) {
                    System.setProperty("SPRING_DATASOURCE_USERNAME",
                            URLDecoder.decode(parts[0], StandardCharsets.UTF_8));
                }
                if (isUnset("SPRING_DATASOURCE_PASSWORD") && parts.length == 2) {
                    System.setProperty("SPRING_DATASOURCE_PASSWORD",
                            URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
                }
            }
            log.info("Normalized PostgreSQL URL into JDBC datasource for host: {}", host);
        } catch (Exception ex) {
            log.warn("Could not parse raw PostgreSQL URL for normalization: {}", ex.getMessage());
        }
    }

    private static boolean isUnset(String key) {
        String prop = System.getProperty(key);
        String env = System.getenv(key);
        return (prop == null || prop.isBlank()) && (env == null || env.isBlank());
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return null;
    }

    private static void loadDotenv() {
        File[] candidateFiles = {
                new File(".env"),
                new File("../.env"),
                new File("backend/.env")
        };

        for (File file : candidateFiles) {
            if (file.exists() && file.isFile()) {
                try {
                    List<String> lines = Files.readAllLines(file.toPath());
                    for (String line : lines) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                            continue;
                        }
                        int eqIdx = trimmed.indexOf('=');
                        String key = trimmed.substring(0, eqIdx).trim();
                        String value = trimmed.substring(eqIdx + 1).trim();
                        if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
                            value = value.substring(1, value.length() - 1);
                        }
                        if (System.getProperty(key) == null && System.getenv(key) == null) {
                            System.setProperty(key, value);
                        }
                    }
                    log.info("Successfully loaded environment variables from: {}", file.getAbsolutePath());
                    break;
                } catch (Exception e) {
                    log.warn("Failed reading .env file from {}: {}", file.getAbsolutePath(), e.getMessage());
                }
            }
        }
    }
}

package com.attendance.config;

import com.attendance.service.BiometricService;
import com.attendance.service.FastApiBiometricClient;
import com.attendance.service.MockBiometricService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class BiometricServiceConfig {

    private static final Logger log = LoggerFactory.getLogger(BiometricServiceConfig.class);

    @Bean
    @Primary
    public BiometricService biometricService(
            @Value("${app.biometric.provider:mock}") String provider,
            FastApiBiometricClient fastApiClient,
            MockBiometricService mockService) {

        if ("fastapi".equalsIgnoreCase(provider)) {
            log.info("Biometric provider set to: FASTAPI (Connecting to Python microservice)");
            return fastApiClient;
        } else {
            log.warn("Biometric provider set to: MOCK (Local development emulation active)");
            return mockService;
        }
    }
}

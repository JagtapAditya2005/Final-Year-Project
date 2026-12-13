package com.attendance.service;

import com.attendance.dto.BiometricDtos.BiometricEnrollRequest;
import com.attendance.dto.BiometricDtos.BiometricEnrollResponse;
import com.attendance.dto.BiometricDtos.BiometricVerifyRequest;
import com.attendance.dto.BiometricDtos.BiometricVerifyResponse;
import com.attendance.exception.BiometricVerificationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service("fastapiBiometricService")
public class FastApiBiometricClient implements BiometricService {

    private static final Logger log = LoggerFactory.getLogger(FastApiBiometricClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String baseUrl;
    private final String serviceToken;
    private final double minConfidenceThreshold;
    private final double minSimilarityThreshold;

    public FastApiBiometricClient(
            @Value("${app.biometric.base-url:http://127.0.0.1:8000}") String baseUrl,
            @Value("${app.biometric.service-token:}") String serviceToken,
            @Value("${app.biometric.timeout-ms:120000}") int timeoutMs,
            @Value("${app.biometric.confidence-threshold:0.60}") double minConfidenceThreshold,
            @Value("${app.biometric.similarity-threshold:0.65}") double minSimilarityThreshold) {

        this.baseUrl = baseUrl;
        this.serviceToken = serviceToken;
        this.minConfidenceThreshold = minConfidenceThreshold;
        this.minSimilarityThreshold = minSimilarityThreshold;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public BiometricVerifyResponse verifyStaffIdentity(BiometricVerifyRequest request) {
        if (request.getImageBytes() == null || request.getImageBytes().length == 0) {
            throw new BiometricVerificationException("No face image data provided for verification");
        }

        log.info("Sending biometric verification request to FastAPI microservice for staff: {}", request.getExpectedStaffId());

        try {
            ByteArrayResource fileResource = new ByteArrayResource(request.getImageBytes()) {
                @Override
                public String getFilename() {
                    return "face_capture.jpg";
                }
            };

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("file", fileResource);
            if (StringUtils.hasText(request.getExpectedStaffId())) {
                body.add("expected_staff_id", request.getExpectedStaffId());
            }
            if (StringUtils.hasText(request.getExpectedStaffName())) {
                body.add("expected_staff_name", request.getExpectedStaffName());
            }

            RestClient.RequestBodySpec requestSpec = restClient.post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/verify")
                            .queryParam("model_type", "facenet")
                            .build())
                    .contentType(MediaType.MULTIPART_FORM_DATA);

            if (StringUtils.hasText(serviceToken)) {
                requestSpec.header("Authorization", "Bearer " + serviceToken);
                requestSpec.header("X-Internal-Api-Key", serviceToken);
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> rawResponse = requestSpec
                    .body(body)
                    .retrieve()
                    .body(Map.class);

            if (rawResponse == null) {
                throw new BiometricVerificationException("Received empty response from biometric microservice");
            }

            BiometricVerifyResponse response = new BiometricVerifyResponse();
            response.setSuccess(Boolean.TRUE.equals(rawResponse.get("success")));
            response.setMatch(Boolean.TRUE.equals(rawResponse.get("match")));
            response.setVerifiedStaffId((String) rawResponse.get("verified_staff_id"));
            response.setVerifiedStaffName((String) rawResponse.get("verified_staff_name"));
            response.setModelUsed((String) rawResponse.get("model_used"));
            response.setMessage((String) rawResponse.get("message"));

            if (rawResponse.get("confidence") instanceof Number num) {
                response.setConfidence(num.doubleValue());
            } else {
                response.setConfidence(0.0);
            }

            if (rawResponse.get("similarity_score") instanceof Number num) {
                response.setSimilarityScore(num.doubleValue());
            } else {
                response.setSimilarityScore(0.0);
            }

            response.setFaceDetected(response.getConfidence() != null && response.getConfidence() > 0.0);
            response.setLivenessPassed(true);

            // Additional threshold checks enforced on Spring Boot backend
            if (response.isMatch() && response.getConfidence() != null && response.getConfidence() < minConfidenceThreshold) {
                log.warn("FastAPI match accepted but confidence {} below minimum configured threshold {}",
                        response.getConfidence(), minConfidenceThreshold);
                response.setMatch(false);
                response.setMessage("Confidence score below system security threshold.");
            }
            if (response.isMatch() && response.getSimilarityScore() != null && response.getSimilarityScore() < minSimilarityThreshold) {
                log.warn("FastAPI match accepted but similarity {} below minimum configured threshold {}",
                        response.getSimilarityScore(), minSimilarityThreshold);
                response.setMatch(false);
                response.setMessage("Face similarity score below system security threshold.");
            }

            return response;

        } catch (BiometricVerificationException bve) {
            throw bve;
        } catch (Exception ex) {
            log.error("Biometric microservice communication failure: {}", ex.getMessage());
            throw new BiometricVerificationException("Failed to reach biometric verification service: " + ex.getMessage());
        }
    }

    @Override
    public BiometricEnrollResponse enrollStaff(BiometricEnrollRequest request) {
        if (request.getImagesBase64() == null || request.getImagesBase64().isEmpty()) {
            throw new BiometricVerificationException("No face images provided for biometric enrollment.");
        }

        log.info("Sending biometric enrollment and retrain request to FastAPI for staff: {} ({}) with {} images",
                request.getStaffName(), request.getStaffId(), request.getImagesBase64().size());

        try {
            Map<String, Object> requestPayload = Map.of(
                    "staff_id", request.getStaffId(),
                    "staff_name", request.getStaffName(),
                    "images_base64", request.getImagesBase64(),
                    "retrain", request.isRetrain()
            );

            RestClient.RequestBodySpec requestSpec = restClient.post()
                    .uri("/api/v1/enroll")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.ALL)
                    .body(requestPayload);

            if (StringUtils.hasText(serviceToken)) {
                requestSpec.header("Authorization", "Bearer " + serviceToken);
                requestSpec.header("X-Internal-Api-Key", serviceToken);
            }

            byte[] responseBytes = requestSpec
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (clientReq, clientResp) -> {
                        String errBody = new String(clientResp.getBody().readAllBytes(), StandardCharsets.UTF_8);
                        log.error("Biometric enrollment error from FastAPI [{}]: {}", clientResp.getStatusCode(), errBody);
                        throw new BiometricVerificationException("Biometric model service error (" + clientResp.getStatusCode() + "): " + errBody);
                    })
                    .body(byte[].class);

            if (responseBytes == null || responseBytes.length == 0) {
                throw new BiometricVerificationException("Received empty response from biometric enrollment service");
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> rawResponse = objectMapper.readValue(responseBytes, Map.class);

            BiometricEnrollResponse response = new BiometricEnrollResponse();
            response.setSuccess(Boolean.TRUE.equals(rawResponse.get("success")));
            response.setStaffId((String) rawResponse.get("staff_id"));
            response.setStaffName((String) rawResponse.get("staff_name"));
            response.setMessage((String) rawResponse.get("message"));

            if (rawResponse.get("samples_enrolled") instanceof Number num) {
                response.setSamplesEnrolled(num.intValue());
            }
            if (rawResponse.get("total_images") instanceof Number num) {
                response.setTotalImages(num.intValue());
            }
            if (rawResponse.get("total_classes") instanceof Number num) {
                response.setTotalClasses(num.intValue());
            }
            if (rawResponse.get("classes") instanceof List<?> list) {
                List<String> classes = new ArrayList<>();
                for (Object o : list) {
                    if (o != null) classes.add(o.toString());
                }
                response.setClasses(classes);
            }
            if (rawResponse.get("train_accuracy") instanceof Number num) {
                response.setTrainAccuracy(num.doubleValue());
            }
            if (rawResponse.get("test_accuracy") instanceof Number num) {
                response.setTestAccuracy(num.doubleValue());
            }

            log.info("FaceNet model retrained and loaded for {}. Total classes: {}, samples: {}",
                    response.getStaffName(), response.getTotalClasses(), response.getSamplesEnrolled());

            return response;

        } catch (BiometricVerificationException bve) {
            throw bve;
        } catch (Exception ex) {
            log.error("Biometric enrollment failed for staff {}: {}", request.getStaffId(), ex.getMessage());
            throw new BiometricVerificationException("Failed to complete biometric enrollment: " + ex.getMessage());
        }
    }

    @Override
    public boolean isAvailable() {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> health = restClient.get()
                    .uri("/health")
                    .retrieve()
                    .body(Map.class);
            return health != null && "UP".equalsIgnoreCase((String) health.get("status"));
        } catch (Exception ex) {
            return false;
        }
    }

    @Override
    public String getProviderName() {
        return "FastAPI (FaceNet VGGFace2 + BlazeFace)";
    }
}

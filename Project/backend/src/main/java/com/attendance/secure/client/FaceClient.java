package com.attendance.secure.client;

import com.attendance.exception.BiometricVerificationException;
import com.attendance.secure.config.SecureAttendanceProperties;
import com.attendance.secure.dto.FaceClientDtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

@Component
public class FaceClient {

    private static final Logger log = LoggerFactory.getLogger(FaceClient.class);

    private final RestClient restClient;
    private final SecureAttendanceProperties properties;

    public FaceClient(SecureAttendanceProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(properties.getTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(properties.getTimeoutMs()));

        this.restClient = RestClient.builder()
                .baseUrl(properties.getFaceServiceUrl())
                .requestFactory(requestFactory)
                .build();
    }

    public AnalyzeSequenceResponse passiveVerify(
            List<MultipartFile> frames,
            String metaJson,
            String expectedStaffId,
            String expectedStaffName,
            String enrolledTemplatesJson) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        for (int i = 0; i < frames.size(); i++) {
            body.add("frames", toFilePart(frames.get(i), "frame_" + i + ".jpg"));
        }
        if (StringUtils.hasText(metaJson)) {
            body.add("meta", metaJson);
        }
        if (StringUtils.hasText(expectedStaffId)) {
            body.add("expected_staff_id", expectedStaffId);
        }
        if (StringUtils.hasText(expectedStaffName)) {
            body.add("expected_staff_name", expectedStaffName);
        }
        if (StringUtils.hasText(enrolledTemplatesJson)) {
            body.add("enrolled_templates_json", enrolledTemplatesJson);
        }

        return executeMultipartPost("/v1/passive-verify", body, AnalyzeSequenceResponse.class);
    }

    public AnalyzeSequenceResponse analyzeSequence(List<MultipartFile> frames, String metaJson) {
        return passiveVerify(frames, metaJson, null, null, null);
    }

    public AnalyzeSequenceResponse analyzeSequence(
            List<MultipartFile> frames,
            String metaJson,
            String expectedStaffId,
            String expectedStaffName,
            String enrolledTemplatesJson) {
        return passiveVerify(frames, metaJson, expectedStaffId, expectedStaffName, enrolledTemplatesJson);
    }

    public VerificationInitResponse initVerification(
            String staffCode, String verificationSessionId, String requestType, boolean hasDbTemplate) {
        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri("/v1/verification/init")
                    .contentType(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(properties.getFaceServiceApiKey())) {
                spec.header("X-Internal-Api-Key", properties.getFaceServiceApiKey());
            }
            return spec.body(java.util.Map.of(
                    "staff_code", staffCode,
                    "verification_session_id", verificationSessionId,
                    "request_type", requestType,
                    "has_db_template", hasDbTemplate
            )).retrieve().body(VerificationInitResponse.class);
        } catch (Exception ex) {
            log.warn("Face service verification init warning for {}: {}", staffCode, ex.getMessage());
            VerificationInitResponse fallback = new VerificationInitResponse();
            fallback.setStaffCode(staffCode);
            fallback.setVerificationSessionId(verificationSessionId);
            fallback.setRequestType(requestType);
            fallback.setEnrolled(hasDbTemplate);
            fallback.setStatus(hasDbTemplate ? "READY" : "NOT_ENROLLED");
            return fallback;
        }
    }

    public void deleteBiometrics(String staffCode) {
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.delete()
                    .uri("/v1/biometrics/{staffId}", staffCode);
            if (StringUtils.hasText(properties.getFaceServiceApiKey())) {
                spec.header("X-Internal-Api-Key", properties.getFaceServiceApiKey());
            }
            spec.retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Face service deleteBiometrics warning for {}: {}", staffCode, ex.getMessage());
        }
    }

    public EmbedResponse extractEmbedding(MultipartFile image) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", toFilePart(image, "neutral.jpg"));
        return executeMultipartPost("/v1/embed", body, EmbedResponse.class);
    }

    public EmbedResponse extractEmbeddingFromBytes(byte[] imageBytes, String filename) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", toBytePart(imageBytes, filename != null ? filename : "face.jpg"));
        return executeMultipartPost("/v1/embed", body, EmbedResponse.class);
    }

    public EmbedBatchResponse extractEmbeddingBatch(List<byte[]> images) {
        return extractEmbeddingBatch(images, null);
    }

    public EmbedBatchResponse extractEmbeddingBatch(List<byte[]> images, String staffCode) {
        if (images == null || images.isEmpty()) {
            throw new BiometricVerificationException("No face images provided for embedding extraction.");
        }
        int limit = Math.min(images.size(), 100);
        int chunkSize = 25;
        List<EmbedBatchItemResult> allResults = new java.util.ArrayList<>();
        List<List<Double>> allValidEmbeddings = new java.util.ArrayList<>();
        List<Double> fallbackMean = null;

        for (int start = 0; start < limit; start += chunkSize) {
            int end = Math.min(start + chunkSize, limit);
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            if (StringUtils.hasText(staffCode)) {
                body.add("staff_code", staffCode.trim().toUpperCase());
            }
            for (int i = start; i < end; i++) {
                body.add("images", toBytePart(images.get(i), "enroll_" + i + ".jpg"));
            }
            EmbedBatchResponse chunkResp = executeMultipartPost("/v1/embed-batch", body, EmbedBatchResponse.class);
            if (chunkResp != null) {
                if (chunkResp.getResults() != null) {
                    for (EmbedBatchItemResult item : chunkResp.getResults()) {
                        allResults.add(item);
                        if (item.isHasEmbedding() && item.getEmbedding() != null && !item.getEmbedding().isEmpty()) {
                            allValidEmbeddings.add(item.getEmbedding());
                        }
                    }
                }
                if (fallbackMean == null && chunkResp.getMeanEmbedding() != null) {
                    fallbackMean = chunkResp.getMeanEmbedding();
                }
            }
        }

        EmbedBatchResponse aggregated = new EmbedBatchResponse();
        aggregated.setResults(allResults);
        aggregated.setTotalCount(limit);
        if (!allValidEmbeddings.isEmpty()) {
            aggregated.setValidCount(allValidEmbeddings.size());
            aggregated.setMeanEmbedding(computeL2NormalizedMean(allValidEmbeddings));
        } else {
            aggregated.setValidCount(fallbackMean != null ? 1 : 0);
            aggregated.setMeanEmbedding(fallbackMean);
        }
        return aggregated;
    }

    private List<Double> computeL2NormalizedMean(List<List<Double>> embeddings) {
        int dim = embeddings.get(0).size();
        double[] sum = new double[dim];
        int count = 0;
        for (List<Double> emb : embeddings) {
            if (emb.size() != dim) continue;
            for (int d = 0; d < dim; d++) {
                sum[d] += emb.get(d);
            }
            count++;
        }
        if (count == 0) return null;
        double normSq = 0.0;
        for (int d = 0; d < dim; d++) {
            sum[d] /= count;
            normSq += sum[d] * sum[d];
        }
        double norm = Math.sqrt(normSq);
        List<Double> mean = new java.util.ArrayList<>(dim);
        for (int d = 0; d < dim; d++) {
            double val = norm > 1e-7 ? sum[d] / norm : sum[d];
            mean.add(Math.round(val * 1_000_000.0) / 1_000_000.0);
        }
        return mean;
    }

    public IdentifyResponse identifyLegacy(MultipartFile image) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", toFilePart(image, "neutral.jpg"));
        return executeMultipartPost("/v1/identify", body, IdentifyResponse.class);
    }

    private <T> T executeMultipartPost(String uri, MultiValueMap<String, Object> body, Class<T> responseType) {
        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri(uri)
                    .contentType(MediaType.MULTIPART_FORM_DATA);

            if (StringUtils.hasText(properties.getFaceServiceApiKey())) {
                spec.header("X-Internal-Api-Key", properties.getFaceServiceApiKey());
            }

            T result = spec.body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, resp) -> {
                        String err = new String(resp.getBody().readAllBytes(), StandardCharsets.UTF_8);
                        log.error("Face service {} returned [{}]: {}", uri, resp.getStatusCode(), err);
                        throw new BiometricVerificationException("Face verification service rejected request: " + err);
                    })
                    .body(responseType);

            if (result == null) {
                throw new BiometricVerificationException("Empty response from face service at " + uri);
            }
            return result;
        } catch (BiometricVerificationException bve) {
            throw bve;
        } catch (Exception ex) {
            log.error("Failed calling face service {}: {}", uri, ex.getMessage());
            throw new BiometricVerificationException("Failed to communicate with face verification service: " + ex.getMessage());
        }
    }

    private HttpEntity<ByteArrayResource> toBytePart(byte[] bytes, String filename) {
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_JPEG);
        return new HttpEntity<>(resource, headers);
    }

    private HttpEntity<ByteArrayResource> toFilePart(MultipartFile file, String fallbackName) {
        try {
            byte[] bytes = file.getBytes();
            String filename = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : fallbackName;
            ByteArrayResource resource = new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            };
            HttpHeaders headers = new HttpHeaders();
            MediaType mediaType = MediaType.IMAGE_JPEG;
            if (StringUtils.hasText(file.getContentType())) {
                try {
                    mediaType = MediaType.parseMediaType(file.getContentType());
                } catch (Exception ignored) {
                }
            }
            headers.setContentType(mediaType);
            return new HttpEntity<>(resource, headers);
        } catch (IOException ex) {
            throw new BiometricVerificationException("Could not read uploaded frame: " + ex.getMessage());
        }
    }
}


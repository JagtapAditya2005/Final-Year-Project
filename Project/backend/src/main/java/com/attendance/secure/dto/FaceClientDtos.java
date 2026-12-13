package com.attendance.secure.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

public class FaceClientDtos {

    public static class AnalyzeSequenceResponse {
        @JsonProperty("antispoof_status")
        private String antispoofStatus;

        @JsonProperty("liveness_passed")
        private boolean livenessPassed;

        @JsonProperty("liveness_score")
        private double livenessScore;

        private Map<String, LivenessCheckDetail> checks;

        @JsonProperty("antispoof_details")
        private Map<String, Object> antispoofDetails;

        @JsonProperty("neutral_embedding")
        private List<Double> neutralEmbedding;

        @JsonProperty("continuity_ok")
        private boolean continuityOk;

        @JsonProperty("verification_status")
        private String verificationStatus;

        private Boolean match;
        private Double confidence;

        @JsonProperty("similarity_score")
        private Double similarityScore;

        @JsonProperty("timings_ms")
        private Map<String, Double> timingsMs;

        @JsonProperty("identity")
        private IdentifyResponse identity;

        public String getAntispoofStatus() { return antispoofStatus; }
        public void setAntispoofStatus(String antispoofStatus) { this.antispoofStatus = antispoofStatus; }

        public boolean isLivenessPassed() { return livenessPassed; }
        public void setLivenessPassed(boolean livenessPassed) { this.livenessPassed = livenessPassed; }

        public double getLivenessScore() { return livenessScore; }
        public void setLivenessScore(double livenessScore) { this.livenessScore = livenessScore; }

        public Map<String, LivenessCheckDetail> getChecks() { return checks; }
        public void setChecks(Map<String, LivenessCheckDetail> checks) { this.checks = checks; }

        public Map<String, Object> getAntispoofDetails() { return antispoofDetails; }
        public void setAntispoofDetails(Map<String, Object> antispoofDetails) { this.antispoofDetails = antispoofDetails; }

        public List<Double> getNeutralEmbedding() { return neutralEmbedding; }
        public void setNeutralEmbedding(List<Double> neutralEmbedding) { this.neutralEmbedding = neutralEmbedding; }

        public boolean isContinuityOk() { return continuityOk; }
        public void setContinuityOk(boolean continuityOk) { this.continuityOk = continuityOk; }

        public String getVerificationStatus() { return verificationStatus; }
        public void setVerificationStatus(String verificationStatus) { this.verificationStatus = verificationStatus; }

        public Boolean getMatch() { return match; }
        public void setMatch(Boolean match) { this.match = match; }

        public Double getConfidence() { return confidence; }
        public void setConfidence(Double confidence) { this.confidence = confidence; }

        public Double getSimilarityScore() { return similarityScore; }
        public void setSimilarityScore(Double similarityScore) { this.similarityScore = similarityScore; }

        public Map<String, Double> getTimingsMs() { return timingsMs; }
        public void setTimingsMs(Map<String, Double> timingsMs) { this.timingsMs = timingsMs; }

        public IdentifyResponse getIdentity() { return identity; }
        public void setIdentity(IdentifyResponse identity) { this.identity = identity; }
    }

    public static class VerificationInitResponse {
        @JsonProperty("verification_session_id")
        private String verificationSessionId;
        @JsonProperty("staff_code")
        private String staffCode;
        @JsonProperty("request_type")
        private String requestType;
        private boolean enrolled;
        private String status;

        public String getVerificationSessionId() { return verificationSessionId; }
        public void setVerificationSessionId(String verificationSessionId) { this.verificationSessionId = verificationSessionId; }
        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }
        public String getRequestType() { return requestType; }
        public void setRequestType(String requestType) { this.requestType = requestType; }
        public boolean isEnrolled() { return enrolled; }
        public void setEnrolled(boolean enrolled) { this.enrolled = enrolled; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class LivenessCheckDetail {
        private boolean passed;
        private Object value;
        private String code;

        public boolean isPassed() { return passed; }
        public void setPassed(boolean passed) { this.passed = passed; }

        public Object getValue() { return value; }
        public void setValue(Object value) { this.value = value; }

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
    }

    public static class EmbedResponse {
        private int faces;
        private Map<String, Object> quality;
        private List<Double> embedding;

        public int getFaces() { return faces; }
        public void setFaces(int faces) { this.faces = faces; }

        public Map<String, Object> getQuality() { return quality; }
        public void setQuality(Map<String, Object> quality) { this.quality = quality; }

        public List<Double> getEmbedding() { return embedding; }
        public void setEmbedding(List<Double> embedding) { this.embedding = embedding; }
    }

    public static class EmbedBatchItemResult {
        private String filename;

        @JsonProperty("saved_filename")
        private String savedFilename;

        @JsonProperty("has_embedding")
        private boolean hasEmbedding;

        private List<Double> embedding;
        private Map<String, Object> quality;

        public String getFilename() { return filename; }
        public void setFilename(String filename) { this.filename = filename; }

        public String getSavedFilename() { return savedFilename; }
        public void setSavedFilename(String savedFilename) { this.savedFilename = savedFilename; }

        public boolean isHasEmbedding() { return hasEmbedding; }
        public void setHasEmbedding(boolean hasEmbedding) { this.hasEmbedding = hasEmbedding; }

        public List<Double> getEmbedding() { return embedding; }
        public void setEmbedding(List<Double> embedding) { this.embedding = embedding; }

        public Map<String, Object> getQuality() { return quality; }
        public void setQuality(Map<String, Object> quality) { this.quality = quality; }
    }

    public static class EmbedBatchResponse {
        private List<EmbedBatchItemResult> results;

        @JsonProperty("valid_count")
        private int validCount;

        @JsonProperty("total_count")
        private int totalCount;

        @JsonProperty("mean_embedding")
        private List<Double> meanEmbedding;

        public List<EmbedBatchItemResult> getResults() { return results; }
        public void setResults(List<EmbedBatchItemResult> results) { this.results = results; }

        public int getValidCount() { return validCount; }
        public void setValidCount(int validCount) { this.validCount = validCount; }

        public int getTotalCount() { return totalCount; }
        public void setTotalCount(int totalCount) { this.totalCount = totalCount; }

        public List<Double> getMeanEmbedding() { return meanEmbedding; }
        public void setMeanEmbedding(List<Double> meanEmbedding) { this.meanEmbedding = meanEmbedding; }
    }

    public static class IdentifyResponse {
        private boolean success;

        @JsonProperty("face_detected")
        private boolean faceDetected;

        @JsonProperty("staff_id")
        private String staffId;

        @JsonProperty("staff_name")
        private String staffName;

        @JsonProperty("is_verified")
        private boolean isVerified;

        private double confidence;

        @JsonProperty("similarity_score")
        private double similarityScore;

        @JsonProperty("model_used")
        private String modelUsed;

        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }

        public boolean isFaceDetected() { return faceDetected; }
        public void setFaceDetected(boolean faceDetected) { this.faceDetected = faceDetected; }

        public String getStaffId() { return staffId; }
        public void setStaffId(String staffId) { this.staffId = staffId; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public boolean isVerified() { return isVerified; }
        public void setVerified(boolean verified) { isVerified = verified; }

        public double getConfidence() { return confidence; }
        public void setConfidence(double confidence) { this.confidence = confidence; }

        public double getSimilarityScore() { return similarityScore; }
        public void setSimilarityScore(double similarityScore) { this.similarityScore = similarityScore; }

        public String getModelUsed() { return modelUsed; }
        public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }
    }
}


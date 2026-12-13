package com.attendance.dto;

import com.attendance.entity.EnrollmentStatus;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public class BiometricDtos {

    public static class BiometricEnrollmentRequest {
        @NotNull(message = "Enrollment status is required")
        private EnrollmentStatus status = EnrollmentStatus.ENROLLED;

        private String modelVersion = "facenet-vggface2-v2";
        private Integer totalSamples = 100;
        private String notes;
        private String faceReferenceHash;

        public BiometricEnrollmentRequest() {}

        public EnrollmentStatus getStatus() { return status; }
        public void setStatus(EnrollmentStatus status) { this.status = status; }

        public String getModelVersion() { return modelVersion; }
        public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }

        public Integer getTotalSamples() { return totalSamples; }
        public void setTotalSamples(Integer totalSamples) { this.totalSamples = totalSamples; }

        public String getNotes() { return notes; }
        public void setNotes(String notes) { this.notes = notes; }

        public String getFaceReferenceHash() { return faceReferenceHash; }
        public void setFaceReferenceHash(String faceReferenceHash) { this.faceReferenceHash = faceReferenceHash; }
    }

    public static class BiometricStatusDto {
        private String staffCode;
        private String staffName;
        private EnrollmentStatus status;
        private String modelVersion;
        private Integer totalSamples;
        private OffsetDateTime enrolledAt;
        private String notes;

        public BiometricStatusDto() {}

        public BiometricStatusDto(String staffCode, String staffName, EnrollmentStatus status,
                                  String modelVersion, Integer totalSamples, OffsetDateTime enrolledAt, String notes) {
            this.staffCode = staffCode;
            this.staffName = staffName;
            this.status = status;
            this.modelVersion = modelVersion;
            this.totalSamples = totalSamples;
            this.enrolledAt = enrolledAt;
            this.notes = notes;
        }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public EnrollmentStatus getStatus() { return status; }
        public void setStatus(EnrollmentStatus status) { this.status = status; }

        public String getModelVersion() { return modelVersion; }
        public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }

        public Integer getTotalSamples() { return totalSamples; }
        public void setTotalSamples(Integer totalSamples) { this.totalSamples = totalSamples; }

        public OffsetDateTime getEnrolledAt() { return enrolledAt; }
        public void setEnrolledAt(OffsetDateTime enrolledAt) { this.enrolledAt = enrolledAt; }

        public String getNotes() { return notes; }
        public void setNotes(String notes) { this.notes = notes; }
    }

    public static class BiometricVerifyRequest {
        private String expectedStaffId;
        private String expectedStaffName;
        private String modelType = "facenet";
        private byte[] imageBytes;

        public BiometricVerifyRequest() {}

        public BiometricVerifyRequest(String expectedStaffId, String expectedStaffName, byte[] imageBytes) {
            this.expectedStaffId = expectedStaffId;
            this.expectedStaffName = expectedStaffName;
            this.imageBytes = imageBytes;
            this.modelType = "facenet";
        }

        public String getExpectedStaffId() { return expectedStaffId; }
        public void setExpectedStaffId(String expectedStaffId) { this.expectedStaffId = expectedStaffId; }

        public String getExpectedStaffName() { return expectedStaffName; }
        public void setExpectedStaffName(String expectedStaffName) { this.expectedStaffName = expectedStaffName; }

        public String getModelType() { return modelType; }
        public void setModelType(String modelType) { this.modelType = modelType; }

        public byte[] getImageBytes() { return imageBytes; }
        public void setImageBytes(byte[] imageBytes) { this.imageBytes = imageBytes; }
    }

    public static class BiometricVerifyResponse {
        private boolean success;
        private boolean match;
        private boolean faceDetected;
        private String verifiedStaffId;
        private String verifiedStaffName;
        private Double confidence;
        private Double similarityScore;
        private String modelUsed;
        private String message;
        private boolean livenessPassed = true;

        public BiometricVerifyResponse() {}

        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }

        public boolean isMatch() { return match; }
        public void setMatch(boolean match) { this.match = match; }

        public boolean isFaceDetected() { return faceDetected; }
        public void setFaceDetected(boolean faceDetected) { this.faceDetected = faceDetected; }

        public String getVerifiedStaffId() { return verifiedStaffId; }
        public void setVerifiedStaffId(String verifiedStaffId) { this.verifiedStaffId = verifiedStaffId; }

        public String getVerifiedStaffName() { return verifiedStaffName; }
        public void setVerifiedStaffName(String verifiedStaffName) { this.verifiedStaffName = verifiedStaffName; }

        public Double getConfidence() { return confidence; }
        public void setConfidence(Double confidence) { this.confidence = confidence; }

        public Double getSimilarityScore() { return similarityScore; }
        public void setSimilarityScore(Double similarityScore) { this.similarityScore = similarityScore; }

        public String getModelUsed() { return modelUsed; }
        public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }

        public boolean isLivenessPassed() { return livenessPassed; }
        public void setLivenessPassed(boolean livenessPassed) { this.livenessPassed = livenessPassed; }
    }

    public static class BiometricEnrollRequest {
        private String staffId;
        private String staffName;
        private List<String> imagesBase64 = new ArrayList<>();
        private boolean retrain = true;

        public BiometricEnrollRequest() {}

        public BiometricEnrollRequest(String staffId, String staffName, List<String> imagesBase64) {
            this.staffId = staffId;
            this.staffName = staffName;
            this.imagesBase64 = imagesBase64 != null ? imagesBase64 : new ArrayList<>();
            this.retrain = true;
        }

        public String getStaffId() { return staffId; }
        public void setStaffId(String staffId) { this.staffId = staffId; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public List<String> getImagesBase64() { return imagesBase64; }
        public void setImagesBase64(List<String> imagesBase64) { this.imagesBase64 = imagesBase64; }

        public boolean isRetrain() { return retrain; }
        public void setRetrain(boolean retrain) { this.retrain = retrain; }
    }

    public static class BiometricEnrollResponse {
        private boolean success;
        private String staffId;
        private String staffName;
        private int samplesEnrolled;
        private int totalImages;
        private int totalClasses;
        private List<String> classes = new ArrayList<>();
        private Double trainAccuracy;
        private Double testAccuracy;
        private String message;

        public BiometricEnrollResponse() {}

        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }

        public String getStaffId() { return staffId; }
        public void setStaffId(String staffId) { this.staffId = staffId; }

        public String getStaffName() { return staffName; }
        public void setStaffName(String staffName) { this.staffName = staffName; }

        public int getSamplesEnrolled() { return samplesEnrolled; }
        public void setSamplesEnrolled(int samplesEnrolled) { this.samplesEnrolled = samplesEnrolled; }

        public int getTotalImages() { return totalImages; }
        public void setTotalImages(int totalImages) { this.totalImages = totalImages; }

        public int getTotalClasses() { return totalClasses; }
        public void setTotalClasses(int totalClasses) { this.totalClasses = totalClasses; }

        public List<String> getClasses() { return classes; }
        public void setClasses(List<String> classes) { this.classes = classes; }

        public Double getTrainAccuracy() { return trainAccuracy; }
        public void setTrainAccuracy(Double trainAccuracy) { this.trainAccuracy = trainAccuracy; }

        public Double getTestAccuracy() { return testAccuracy; }
        public void setTestAccuracy(Double testAccuracy) { this.testAccuracy = testAccuracy; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }
}

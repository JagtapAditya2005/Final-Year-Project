package com.attendance.service;

import com.attendance.dto.BiometricDtos.BiometricEnrollRequest;
import com.attendance.dto.BiometricDtos.BiometricEnrollResponse;
import com.attendance.dto.BiometricDtos.BiometricEnrollmentRequest;
import com.attendance.dto.BiometricDtos.BiometricStatusDto;
import com.attendance.dto.StaffDtos.*;
import com.attendance.entity.*;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.BiometricVerificationException;
import com.attendance.exception.ConflictException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.*;
import com.attendance.secure.client.FaceClient;
import com.attendance.secure.config.SecureAttendanceProperties;
import com.attendance.secure.dto.FaceClientDtos.EmbedBatchItemResult;
import com.attendance.secure.dto.FaceClientDtos.EmbedBatchResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class StaffService {

    private static final Logger log = LoggerFactory.getLogger(StaffService.class);

    private final StaffProfileRepository staffProfileRepository;
    private final UserRepository userRepository;
    private final BiometricEnrollmentRepository biometricEnrollmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final BiometricService biometricService;
    private final FaceClient faceClient;
    private final SecureAttendanceProperties secureAttendanceProperties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FaceTemplateRepository faceTemplateRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DepartmentRepository departmentRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DesignationRepository designationRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LeaveTypeRepository leaveTypeRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LeaveBalanceRepository leaveBalanceRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SalaryStructureRepository salaryStructureRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AuditLogRepository auditLogRepository;

    public StaffService(
            StaffProfileRepository staffProfileRepository,
            UserRepository userRepository,
            BiometricEnrollmentRepository biometricEnrollmentRepository,
            PasswordEncoder passwordEncoder,
            BiometricService biometricService,
            FaceClient faceClient,
            SecureAttendanceProperties secureAttendanceProperties) {
        this.staffProfileRepository = staffProfileRepository;
        this.userRepository = userRepository;
        this.biometricEnrollmentRepository = biometricEnrollmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.biometricService = biometricService;
        this.faceClient = faceClient;
        this.secureAttendanceProperties = secureAttendanceProperties;
    }

    @Transactional
    public StaffResponseDto createStaff(CreateStaffRequest request) {
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new ConflictException("Username '" + request.getUsername() + "' is already taken");
        }
        if (userRepository.existsByEmail(request.getEmail()) || staffProfileRepository.existsByEmail(request.getEmail())) {
            throw new ConflictException("Email '" + request.getEmail() + "' is already registered");
        }
        String staffCode = request.getStaffCode();
        if (staffCode == null || staffCode.trim().isEmpty()) {
            staffCode = getNextAvailableStaffCode();
        } else {
            staffCode = staffCode.trim().toUpperCase();
        }

        if (staffProfileRepository.existsByStaffCode(staffCode)) {
            throw new ConflictException("Staff Code '" + staffCode + "' is already assigned");
        }

        String mobileNumber = request.getMobileNumber().trim();
        String profilePhone = (request.getPhone() != null && !request.getPhone().isBlank())
                ? request.getPhone().trim()
                : mobileNumber;

        User user = new User(
                request.getUsername(),
                request.getEmail(),
                passwordEncoder.encode(request.getPassword()),
                request.getRole(),
                mobileNumber
        );
        if (request.getRole() == Role.ROLE_STAFF) {
            user.setMobileVerified(false);
            user.setMustChangePassword(true);
        }
        user = userRepository.save(user);

        StaffProfile profile = new StaffProfile(
                user,
                staffCode,
                request.getFirstName(),
                request.getLastName(),
                request.getEmail(),
                profilePhone,
                request.getDepartment(),
                request.getDesignation()
        );
        profile = staffProfileRepository.save(profile);
        syncDepartmentAndDesignation(profile, request.getDepartment(), request.getDesignation());
        seedDefaultsForNewStaff(profile);

        BiometricEnrollment enrollment;
        if (request.getFaceImages() != null && !request.getFaceImages().isEmpty()) {
            enrollment = enrollFaceImages(profile, request.getFaceImages(), false);
        } else {
            enrollment = new BiometricEnrollment(
                    profile,
                    EnrollmentStatus.NOT_ENROLLED,
                    "facenet-vggface2-v2",
                    0
            );
        }
        biometricEnrollmentRepository.save(enrollment);

        return mapToDto(profile, enrollment);
    }

    @Transactional(readOnly = true)
    public Page<StaffResponseDto> getStaff(String search, String department, Boolean active, Pageable pageable) {
        String searchTerm = (search != null && !search.trim().isEmpty()) ? search.trim().toLowerCase() : null;
        String deptTerm = (department != null && !department.trim().isEmpty()) ? department.trim() : null;

        Specification<StaffProfile> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (searchTerm != null) {
                String pattern = "%" + searchTerm + "%";
                Predicate searchPred = cb.or(
                        cb.like(cb.lower(root.get("staffCode")), pattern),
                        cb.like(cb.lower(root.get("firstName")), pattern),
                        cb.like(cb.lower(root.get("lastName")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(root.get("department")), pattern)
                );
                predicates.add(searchPred);
            }

            if (deptTerm != null) {
                predicates.add(cb.equal(root.get("department"), deptTerm));
            }

            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }

            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<StaffProfile> pageRes = staffProfileRepository.findAll(spec, pageable);
        List<Long> profileIds = pageRes.getContent().stream().map(StaffProfile::getId).toList();
        Map<Long, BiometricEnrollment> enrollmentMap = new HashMap<>();
        if (!profileIds.isEmpty()) {
            for (BiometricEnrollment be : biometricEnrollmentRepository.findByStaffProfileIdIn(profileIds)) {
                if (be.getStaffProfile() != null) {
                    enrollmentMap.put(be.getStaffProfile().getId(), be);
                }
            }
        }
        return pageRes.map(profile -> mapToDto(profile, enrollmentMap.get(profile.getId())));
    }

    @Transactional(readOnly = true)
    public StaffResponseDto getStaffById(Long staffId) {
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));
        BiometricEnrollment be = biometricEnrollmentRepository.findByStaffProfileId(profile.getId()).orElse(null);
        return mapToDto(profile, be);
    }

    @Transactional(readOnly = true)
    public StaffResponseDto getStaffByCode(String staffCode) {
        StaffProfile profile = staffProfileRepository.findByStaffCode(staffCode)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with code: " + staffCode));
        BiometricEnrollment be = biometricEnrollmentRepository.findByStaffProfileId(profile.getId()).orElse(null);
        return mapToDto(profile, be);
    }

    @Transactional
    public StaffResponseDto updateStaff(Long staffId, UpdateStaffRequest request) {
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));

        if (!profile.getEmail().equalsIgnoreCase(request.getEmail())) {
            if (userRepository.existsByEmail(request.getEmail()) || staffProfileRepository.existsByEmail(request.getEmail())) {
                throw new ConflictException("Email '" + request.getEmail() + "' is already in use by another account");
            }
            profile.setEmail(request.getEmail());
            if (profile.getUser() != null) {
                profile.getUser().setEmail(request.getEmail());
            }
        }

        profile.setFirstName(request.getFirstName());
        profile.setLastName(request.getLastName());
        profile.setPhone(request.getPhone());
        if (profile.getUser() != null && request.getPhone() != null && !request.getPhone().isBlank()) {
            profile.getUser().setMobileNumber(request.getPhone().trim());
        }
        profile.setDepartment(request.getDepartment());
        profile.setDesignation(request.getDesignation());
        syncDepartmentAndDesignation(profile, request.getDepartment(), request.getDesignation());

        profile = staffProfileRepository.save(profile);
        BiometricEnrollment be = biometricEnrollmentRepository.findByStaffProfileId(profile.getId()).orElse(null);
        return mapToDto(profile, be);
    }

    @Transactional
    public StaffResponseDto updateStaffStatus(Long staffId, boolean active) {
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));

        profile.setActive(active);
        if (profile.getUser() != null) {
            profile.getUser().setEnabled(active);
        }

        profile = staffProfileRepository.save(profile);
        BiometricEnrollment be = biometricEnrollmentRepository.findByStaffProfileId(profile.getId()).orElse(null);
        return mapToDto(profile, be);
    }

    @Transactional
    public BiometricStatusDto updateBiometricEnrollment(Long staffId, BiometricEnrollmentRequest request) {
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));

        BiometricEnrollment enrollment = biometricEnrollmentRepository.findByStaffProfileId(profile.getId())
                .orElseGet(() -> new BiometricEnrollment(profile, request.getStatus(), request.getModelVersion(), request.getTotalSamples()));

        enrollment.setStatus(request.getStatus());
        if (request.getModelVersion() != null) enrollment.setModelVersion(request.getModelVersion());
        if (request.getTotalSamples() != null) enrollment.setTotalSamples(request.getTotalSamples());
        if (request.getNotes() != null) enrollment.setNotes(request.getNotes());
        if (request.getFaceReferenceHash() != null) enrollment.setFaceReferenceHash(request.getFaceReferenceHash());
        enrollment.setEnrolledAt(OffsetDateTime.now());

        enrollment = biometricEnrollmentRepository.save(enrollment);

        return new BiometricStatusDto(
                profile.getStaffCode(),
                profile.getFullName(),
                enrollment.getStatus(),
                enrollment.getModelVersion(),
                enrollment.getTotalSamples(),
                enrollment.getEnrolledAt(),
                enrollment.getNotes()
        );
    }

    @Transactional(readOnly = true)
    public BiometricStatusDto getBiometricStatus(Long staffId) {
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));

        BiometricEnrollment enrollment = biometricEnrollmentRepository.findByStaffProfileId(profile.getId())
                .orElse(null);

        if (enrollment == null) {
            return new BiometricStatusDto(
                    profile.getStaffCode(),
                    profile.getFullName(),
                    EnrollmentStatus.NOT_ENROLLED,
                    null,
                    0,
                    null,
                    "Not enrolled"
            );
        }

        return new BiometricStatusDto(
                profile.getStaffCode(),
                profile.getFullName(),
                enrollment.getStatus(),
                enrollment.getModelVersion(),
                enrollment.getTotalSamples(),
                enrollment.getEnrolledAt(),
                enrollment.getNotes()
        );
    }

    @Transactional
    public BiometricStatusDto enrollBiometricFace(Long staffId, List<String> faceImages) {
        return enrollBiometricFace(staffId, faceImages, true, "v1");
    }

    @Transactional
    public BiometricStatusDto enrollBiometricFace(Long staffId, List<String> faceImages, boolean consentGiven, String consentVersion) {
        if (!consentGiven) {
            throw new BadRequestException("Employee biometric consent must be confirmed before enrollment.");
        }
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));

        if (faceImages == null || faceImages.isEmpty()) {
            throw new IllegalArgumentException("At least one face photo is required for biometric enrollment");
        }

        log.info("Enrolling face images for staff {} ({})...", profile.getFullName(), profile.getStaffCode());
        BiometricEnrollment enrollment = enrollFaceImages(profile, faceImages, true);
        enrollment.setConsentGiven(true);
        enrollment.setConsentTimestamp(OffsetDateTime.now());
        enrollment.setConsentVersion(consentVersion != null && !consentVersion.isBlank() ? consentVersion : "v1");
        enrollment.setDeletedAt(null);
        enrollment = biometricEnrollmentRepository.save(enrollment);

        if (auditLogRepository != null) {
            auditLogRepository.save(new AuditLog(profile.getUser(), "BIOMETRIC_ENROLLED", "BiometricEnrollment",
                    String.valueOf(enrollment.getId()),
                    "Biometric templates enrolled for " + profile.getStaffCode() + " (consent " + enrollment.getConsentVersion() + ")", null));
        }

        return new BiometricStatusDto(
                profile.getStaffCode(),
                profile.getFullName(),
                enrollment.getStatus(),
                enrollment.getModelVersion(),
                enrollment.getTotalSamples(),
                enrollment.getEnrolledAt(),
                enrollment.getNotes()
        );
    }

    @Transactional
    public BiometricStatusDto deleteBiometricEnrollment(Long staffId, User actor) {
        StaffProfile profile = staffProfileRepository.findById(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found with id: " + staffId));

        if (faceTemplateRepository != null) {
            faceTemplateRepository.deleteByStaffProfileId(profile.getId());
        }
        if (faceClient != null) {
            faceClient.deleteBiometrics(profile.getStaffCode());
        }

        BiometricEnrollment enrollment = biometricEnrollmentRepository.findByStaffProfileId(profile.getId())
                .orElseGet(() -> new BiometricEnrollment(profile, EnrollmentStatus.NOT_ENROLLED, "facenet-vggface2-v2", 0));
        enrollment.setStatus(EnrollmentStatus.NOT_ENROLLED);
        enrollment.setTotalSamples(0);
        enrollment.setFaceEmbeddingJson(null);
        enrollment.setFaceReferenceHash(null);
        enrollment.setDeletedAt(OffsetDateTime.now());
        enrollment.setNotes("Biometric templates securely deleted at " + OffsetDateTime.now());
        enrollment = biometricEnrollmentRepository.save(enrollment);

        if (auditLogRepository != null) {
            auditLogRepository.save(new AuditLog(actor, "BIOMETRIC_DELETED", "BiometricEnrollment",
                    String.valueOf(enrollment.getId()),
                    "Deleted biometric templates for " + profile.getStaffCode(), null));
        }

        return new BiometricStatusDto(
                profile.getStaffCode(),
                profile.getFullName(),
                enrollment.getStatus(),
                enrollment.getModelVersion(),
                0,
                null,
                enrollment.getNotes()
        );
    }

    private void syncDepartmentAndDesignation(StaffProfile profile, String deptName, String desigName) {
        if (departmentRepository != null && deptName != null && !deptName.isBlank()) {
            Department dept = departmentRepository.findByNameIgnoreCase(deptName.trim())
                    .orElseGet(() -> departmentRepository.save(
                            new Department(deptName.trim().toUpperCase().replaceAll("[^A-Z0-9]+", "_"), deptName.trim(), null)));
            profile.setDepartmentId(dept.getId());
        }
        if (designationRepository != null && desigName != null && !desigName.isBlank()) {
            Designation desig = designationRepository.findByNameIgnoreCase(desigName.trim())
                    .orElseGet(() -> designationRepository.save(
                            new Designation(desigName.trim().toUpperCase().replaceAll("[^A-Z0-9]+", "_"), desigName.trim(), null)));
            profile.setDesignationId(desig.getId());
        }
    }

    private void seedDefaultsForNewStaff(StaffProfile profile) {
        if (salaryStructureRepository != null && salaryStructureRepository.findByStaffProfileId(profile.getId()).isEmpty()) {
            SalaryStructure ss = new SalaryStructure();
            ss.setStaffProfile(profile);
            ss.setMonthlyBasicSalary(new BigDecimal("50000.00"));
            ss.setAllowances(new BigDecimal("10000.00"));
            ss.setEffectiveFrom(LocalDate.now());
            salaryStructureRepository.save(ss);
        }
        if (leaveBalanceRepository != null && leaveTypeRepository != null) {
            int year = LocalDate.now().getYear();
            for (LeaveType lt : leaveTypeRepository.findByActiveTrueOrderByIdAsc()) {
                if (leaveBalanceRepository.findByStaffProfileIdAndLeaveTypeIdAndLeaveYear(profile.getId(), lt.getId(), year).isEmpty()) {
                    LeaveBalance lb = new LeaveBalance();
                    lb.setStaffProfile(profile);
                    lb.setLeaveType(lt);
                    lb.setLeaveYear(year);
                    BigDecimal quota = BigDecimal.valueOf(lt.getAnnualQuota());
                    lb.setAllocatedDays(quota);
                    lb.setUsedDays(BigDecimal.ZERO);
                    lb.setRemainingDays(quota);
                    leaveBalanceRepository.save(lb);
                }
            }
        }
    }

    private BiometricEnrollment enrollFaceImages(StaffProfile profile, List<String> faceImages, boolean throwOnTotalFailure) {
        BiometricEnrollment enrollment = biometricEnrollmentRepository.findByStaffProfileId(profile.getId())
                .orElseGet(() -> new BiometricEnrollment(profile, EnrollmentStatus.NOT_ENROLLED, "facenet-vggface2-v2", 0));

        String embeddingJson = null;
        int validFaceServiceSamples = 0;
        String faceServiceError = null;
        List<FaceTemplate> perImageTemplates = new ArrayList<>();
        boolean faceServiceEnabled = secureAttendanceProperties != null
                && secureAttendanceProperties.isEnabled()
                && faceClient != null;

        if (faceServiceEnabled) {
            try {
                List<byte[]> decodedImages = decodeBase64Images(faceImages);
                if (!decodedImages.isEmpty()) {
                    EmbedBatchResponse batchResp = faceClient.extractEmbeddingBatch(decodedImages, profile.getStaffCode());
                    if (batchResp != null && batchResp.getResults() != null) {
                        Set<String> seenFilenames = new HashSet<>();
                        long existingCount = faceTemplateRepository != null
                                ? faceTemplateRepository.countByStaffProfileIdAndActiveTrueAndImageFilenameIsNotNull(profile.getId())
                                : 0L;
                        int idx = (int) existingCount + 1;
                        for (EmbedBatchItemResult item : batchResp.getResults()) {
                            if (item != null && item.isHasEmbedding() && isValidEmbedding(item.getEmbedding())) {
                                String itemJson = objectMapper.writeValueAsString(item.getEmbedding());
                                String savedFname = item.getSavedFilename();
                                if (savedFname != null && !seenFilenames.add(savedFname)) {
                                    continue;
                                }
                                if (savedFname != null && faceTemplateRepository != null
                                        && faceTemplateRepository.existsByStaffProfileIdAndImageFilename(profile.getId(), savedFname)) {
                                    continue;
                                }
                                perImageTemplates.add(new FaceTemplate(
                                        profile,
                                        "IMG_" + idx++,
                                        savedFname,
                                        itemJson,
                                        1.0,
                                        "facenet-vggface2-v2"
                                ));
                            }
                        }
                    }
                    if (batchResp != null && isValidEmbedding(batchResp.getMeanEmbedding())) {
                        embeddingJson = objectMapper.writeValueAsString(batchResp.getMeanEmbedding());
                        validFaceServiceSamples = Math.max(Math.max(batchResp.getValidCount(), perImageTemplates.size()), 1);
                        log.info("Extracted {} 512-dim FaceNet embedding(s) via face-service for {}.",
                                validFaceServiceSamples, profile.getStaffCode());
                    } else if (!perImageTemplates.isEmpty()) {
                        embeddingJson = perImageTemplates.get(0).getEmbeddingJson();
                        validFaceServiceSamples = perImageTemplates.size();
                    } else {
                        faceServiceError = "No valid face quality frames detected by face-service.";
                    }
                } else {
                    faceServiceError = "No valid base64 face images could be decoded.";
                }
            } catch (Exception ex) {
                faceServiceError = ex.getMessage();
                log.error("face-service embedding extraction failed for {}: {}", profile.getStaffCode(), ex.getMessage());
            }

            if (embeddingJson == null && throwOnTotalFailure) {
                throw new BiometricVerificationException(
                        "Failed to store face images and embeddings: " + (faceServiceError != null ? faceServiceError : "Unknown error"));
            }
        }

        // Only persist embeddings & retrain prediction model when new valid images were actually added
        boolean hasNewValidImages = embeddingJson != null || !faceServiceEnabled;

        int totalSamples = validFaceServiceSamples;
        if (embeddingJson != null && faceTemplateRepository != null) {
            try {
                if (!perImageTemplates.isEmpty()) {
                    faceTemplateRepository.saveAll(perImageTemplates);
                }

                List<FaceTemplate> allPerImage = faceTemplateRepository
                        .findByStaffProfileIdAndActiveTrueAndImageFilenameIsNotNullOrderByIdAsc(profile.getId());
                if (allPerImage != null && !allPerImage.isEmpty()) {
                    totalSamples = allPerImage.size();
                    String combinedMeanJson = computeCombinedMeanEmbeddingJson(allPerImage);
                    if (combinedMeanJson != null) {
                        embeddingJson = combinedMeanJson;
                    }
                }

                final String finalMeanJson = embeddingJson;
                FaceTemplate meanTemplate = faceTemplateRepository
                        .findFirstByStaffProfileIdAndTemplateLabelOrderByIdAsc(profile.getId(), "MEAN_ENROLLED")
                        .orElseGet(() -> new FaceTemplate(
                                profile, "MEAN_ENROLLED", null, finalMeanJson, 1.0, "facenet-vggface2-v2"));
                meanTemplate.setEmbeddingJson(finalMeanJson);
                meanTemplate.setActive(true);
                faceTemplateRepository.save(meanTemplate);
            } catch (RuntimeException dbEx) {
                if (faceClient != null) {
                    faceClient.deleteBiometrics(profile.getStaffCode());
                }
                throw dbEx;
            }
        }

        BiometricEnrollResponse legacyEnrollRes = null;
        String legacyError = null;
        if (hasNewValidImages) {
            try {
                BiometricEnrollRequest enrollReq = new BiometricEnrollRequest(
                        profile.getStaffCode(),
                        profile.getFirstName(),
                        faceImages
                );
                legacyEnrollRes = biometricService.enrollStaff(enrollReq);
            } catch (Exception ex) {
                legacyError = ex.getMessage();
                log.warn("Legacy biometric service enrollment notice for {}: {}", profile.getStaffCode(), ex.getMessage());
            }
        }

        if (embeddingJson != null || (legacyEnrollRes != null && legacyEnrollRes.isSuccess())) {
            if (totalSamples <= 0) {
                totalSamples = validFaceServiceSamples > 0
                        ? validFaceServiceSamples
                        : (legacyEnrollRes != null ? legacyEnrollRes.getSamplesEnrolled() : 1);
            }
            enrollment.setStatus(EnrollmentStatus.ENROLLED);
            enrollment.setModelVersion("facenet-vggface2-v2");
            enrollment.setTotalSamples(totalSamples);
            if (embeddingJson != null) {
                enrollment.setFaceEmbeddingJson(embeddingJson);
            }
            enrollment.setConsentGiven(true);
            if (enrollment.getConsentTimestamp() == null) {
                enrollment.setConsentTimestamp(OffsetDateTime.now());
            }
            if (enrollment.getConsentVersion() == null) {
                enrollment.setConsentVersion("v1");
            }
            enrollment.setDeletedAt(null);
            enrollment.setEnrolledAt(OffsetDateTime.now());
            enrollment.setNotes(embeddingJson != null
                    ? "Enrolled with FaceNet 512-dim embedding + liveness-ready profile (" + totalSamples + " samples)"
                    : "Trained with FaceNet RBF SVM (" + totalSamples + " samples)");
            return enrollment;
        }

        String combinedError = faceServiceError != null ? faceServiceError : (legacyError != null ? legacyError : "Enrollment failed");
        if (throwOnTotalFailure) {
            throw new BiometricVerificationException("Biometric enrollment failed: " + combinedError);
        }
        enrollment.setStatus(EnrollmentStatus.NOT_ENROLLED);
        enrollment.setModelVersion("facenet-vggface2-v2");
        enrollment.setTotalSamples(0);
        enrollment.setNotes("Biometric enrollment pending: " + combinedError);
        return enrollment;
    }

    private String computeCombinedMeanEmbeddingJson(List<FaceTemplate> templates) {
        if (templates == null || templates.isEmpty()) {
            return null;
        }
        double[] sum = new double[512];
        int count = 0;
        for (FaceTemplate ft : templates) {
            if (ft == null || ft.getEmbeddingJson() == null) continue;
            try {
                List<Double> vec = objectMapper.readValue(
                        ft.getEmbeddingJson(),
                        new com.fasterxml.jackson.core.type.TypeReference<List<Double>>() {});
                if (!isValidEmbedding(vec)) continue;
                for (int d = 0; d < 512; d++) {
                    sum[d] += vec.get(d);
                }
                count++;
            } catch (Exception ignored) {
            }
        }
        if (count == 0) {
            return null;
        }
        double normSq = 0.0;
        for (int d = 0; d < 512; d++) {
            sum[d] /= count;
            normSq += sum[d] * sum[d];
        }
        double norm = Math.sqrt(normSq);
        List<Double> mean = new ArrayList<>(512);
        for (int d = 0; d < 512; d++) {
            double val = norm > 1e-7 ? sum[d] / norm : sum[d];
            mean.add(Math.round(val * 1_000_000.0) / 1_000_000.0);
        }
        try {
            return objectMapper.writeValueAsString(mean);
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean isValidEmbedding(List<Double> embedding) {
        if (embedding == null || embedding.size() != 512) {
            return false;
        }
        for (Double val : embedding) {
            if (val == null || !Double.isFinite(val)) {
                return false;
            }
        }
        return true;
    }

    private List<byte[]> decodeBase64Images(List<String> faceImages) {
        List<byte[]> decoded = new ArrayList<>();
        for (String raw : faceImages) {
            if (raw == null || raw.isBlank()) continue;
            String clean = raw.contains(",") ? raw.substring(raw.indexOf(',') + 1) : raw;
            try {
                byte[] bytes = Base64.getDecoder().decode(clean.trim());
                if (bytes.length > 0) {
                    decoded.add(bytes);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return decoded;
    }

    private StaffResponseDto mapToDto(StaffProfile profile, BiometricEnrollment be) {
        StaffResponseDto dto = new StaffResponseDto();
        dto.setId(profile.getId());
        dto.setUserId(profile.getUser() != null ? profile.getUser().getId() : null);
        dto.setUsername(profile.getUser() != null ? profile.getUser().getUsername() : null);
        dto.setStaffCode(profile.getStaffCode());
        dto.setFirstName(profile.getFirstName());
        dto.setLastName(profile.getLastName());
        dto.setFullName(profile.getFullName());
        dto.setEmail(profile.getEmail());
        dto.setMobileNumber(profile.getUser() != null ? profile.getUser().getMobileNumber() : profile.getPhone());
        dto.setPhone(profile.getPhone());
        dto.setDepartment(profile.getDepartment());
        dto.setDesignation(profile.getDesignation());
        dto.setActive(profile.isActive());
        dto.setCreatedAt(profile.getCreatedAt());

        if (be != null) {
            dto.setBiometricStatus(be.getStatus());
            dto.setTotalSamples(be.getTotalSamples());
            dto.setModelVersion(be.getModelVersion());
            dto.setEnrolledAt(be.getEnrolledAt());
        } else {
            dto.setBiometricStatus(EnrollmentStatus.NOT_ENROLLED);
            dto.setTotalSamples(0);
        }

        return dto;
    }

    public String getNextAvailableStaffCode() {
        List<String> codes = staffProfileRepository.findAllStaffCodes();
        int maxNum = 0;
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("^(?:EMP|STF|STAFF)?0*(\\d+)$", java.util.regex.Pattern.CASE_INSENSITIVE);
        for (String code : codes) {
            if (code == null) continue;
            java.util.regex.Matcher matcher = pattern.matcher(code.trim());
            if (matcher.matches()) {
                try {
                    int num = Integer.parseInt(matcher.group(1));
                    if (num > maxNum) {
                        maxNum = num;
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        int nextNum = maxNum + 1;
        String candidate = String.format("EMP%03d", nextNum);
        while (staffProfileRepository.existsByStaffCode(candidate)) {
            nextNum++;
            candidate = String.format("EMP%03d", nextNum);
        }
        return candidate;
    }
}

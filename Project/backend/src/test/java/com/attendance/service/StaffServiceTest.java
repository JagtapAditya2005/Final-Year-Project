package com.attendance.service;

import com.attendance.dto.StaffDtos.CreateStaffRequest;
import com.attendance.dto.StaffDtos.StaffResponseDto;
import com.attendance.entity.Role;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.User;
import com.attendance.exception.ConflictException;
import com.attendance.repository.BiometricEnrollmentRepository;
import com.attendance.repository.StaffProfileRepository;
import com.attendance.repository.UserRepository;
import com.attendance.secure.client.FaceClient;
import com.attendance.secure.config.SecureAttendanceProperties;
import com.attendance.secure.dto.FaceClientDtos.EmbedBatchResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaffServiceTest {

    @Mock
    private StaffProfileRepository staffProfileRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private BiometricEnrollmentRepository biometricEnrollmentRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private BiometricService biometricService;
    @Mock
    private FaceClient faceClient;
    @Mock
    private SecureAttendanceProperties secureAttendanceProperties;

    @InjectMocks
    private StaffService staffService;

    private CreateStaffRequest createRequest;

    @BeforeEach
    void setUp() {
        createRequest = new CreateStaffRequest();
        createRequest.setUsername("newstaff");
        createRequest.setPassword("Secret@123");
        createRequest.setStaffCode("EMP099");
        createRequest.setFirstName("John");
        createRequest.setLastName("Doe");
        createRequest.setEmail("john.doe@attendance.edu");
        createRequest.setMobileNumber("+91 9988776655");
        createRequest.setPhone("+91 9988776655");
        createRequest.setDepartment("Computer Science");
        createRequest.setDesignation("Assistant Professor");
        createRequest.setRole(Role.ROLE_STAFF);
    }

    @Test
    @DisplayName("Should successfully create staff profile and user")
    void testCreateStaffSuccess() {
        when(userRepository.existsByUsername("newstaff")).thenReturn(false);
        when(userRepository.existsByEmail("john.doe@attendance.edu")).thenReturn(false);
        when(staffProfileRepository.existsByEmail("john.doe@attendance.edu")).thenReturn(false);
        when(staffProfileRepository.existsByStaffCode("EMP099")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("bcrypt_hash");

        User user = new User("newstaff", "john.doe@attendance.edu", "bcrypt_hash", Role.ROLE_STAFF, "+91 9988776655");
        user.setId(99L);
        when(userRepository.save(any(User.class))).thenReturn(user);

        StaffProfile profile = new StaffProfile(user, "EMP099", "John", "Doe",
                "john.doe@attendance.edu", "+91 9988776655", "Computer Science", "Assistant Professor");
        profile.setId(299L);
        when(staffProfileRepository.save(any(StaffProfile.class))).thenReturn(profile);

        StaffResponseDto response = staffService.createStaff(createRequest);

        assertNotNull(response);
        assertEquals("EMP099", response.getStaffCode());
        assertEquals("John Doe", response.getFullName());
        assertEquals("+91 9988776655", response.getMobileNumber());
        assertTrue(response.isActive());
        verify(userRepository).save(any(User.class));
        verify(staffProfileRepository).save(any(StaffProfile.class));
        verify(biometricEnrollmentRepository).save(any());
    }

    @Test
    @DisplayName("Should throw ConflictException if username already exists")
    void testCreateStaffDuplicateUsernameThrowsConflict() {
        when(userRepository.existsByUsername("newstaff")).thenReturn(true);

        assertThrows(ConflictException.class, () -> staffService.createStaff(createRequest));
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should update staff active status")
    void testUpdateStaffStatus() {
        User user = new User("john", "john@attendance.edu", "hash", Role.ROLE_STAFF, "123");
        StaffProfile profile = new StaffProfile(user, "EMP099", "John", "Doe",
                "john@attendance.edu", "123", "IT", "Lecturer");
        profile.setId(299L);

        when(staffProfileRepository.findById(299L)).thenReturn(Optional.of(profile));
        when(staffProfileRepository.save(any(StaffProfile.class))).thenReturn(profile);

        StaffResponseDto response = staffService.updateStaffStatus(299L, false);

        assertNotNull(response);
        assertFalse(response.isActive());
        verify(staffProfileRepository).save(profile);
    }

    @Test
    @DisplayName("Should enroll face and retrain model when face images are provided during staff creation")
    void testCreateStaffWithFaceEnrollment() {
        when(userRepository.existsByUsername("newstaff")).thenReturn(false);
        when(userRepository.existsByEmail("john.doe@attendance.edu")).thenReturn(false);
        when(staffProfileRepository.existsByEmail("john.doe@attendance.edu")).thenReturn(false);
        when(staffProfileRepository.existsByStaffCode("EMP099")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("bcrypt_hash");

        User user = new User("newstaff", "john.doe@attendance.edu", "bcrypt_hash", Role.ROLE_STAFF, "+91 9988776655");
        user.setId(99L);
        when(userRepository.save(any(User.class))).thenReturn(user);

        StaffProfile profile = new StaffProfile(user, "EMP099", "John", "Doe",
                "john.doe@attendance.edu", "+91 9988776655", "Computer Science", "Assistant Professor");
        profile.setId(299L);
        when(staffProfileRepository.save(any(StaffProfile.class))).thenReturn(profile);

        createRequest.setFaceImages(java.util.List.of("data:image/jpeg;base64,c2FtcGxl"));

        when(secureAttendanceProperties.isEnabled()).thenReturn(true);
        java.util.List<Double> emb512 = new java.util.ArrayList<>(java.util.Collections.nCopies(512, 0.0));
        emb512.set(0, 1.0);
        EmbedBatchResponse batchResp = new EmbedBatchResponse();
        batchResp.setValidCount(1);
        batchResp.setTotalCount(1);
        batchResp.setMeanEmbedding(emb512);
        when(faceClient.extractEmbeddingBatch(any(), eq("EMP099"))).thenReturn(batchResp);

        com.attendance.dto.BiometricDtos.BiometricEnrollResponse enrollRes = new com.attendance.dto.BiometricDtos.BiometricEnrollResponse();
        enrollRes.setSuccess(true);
        enrollRes.setStaffId("EMP099");
        enrollRes.setStaffName("John");
        enrollRes.setSamplesEnrolled(20);
        when(biometricService.enrollStaff(any())).thenReturn(enrollRes);

        StaffResponseDto response = staffService.createStaff(createRequest);

        assertNotNull(response);
        verify(faceClient).extractEmbeddingBatch(any(), eq("EMP099"));
        verify(biometricService).enrollStaff(any());
        verify(biometricEnrollmentRepository).save(any());
    }

    @Test
    @DisplayName("Should enroll captured staff images via face-service even when legacy biometricService fails")
    void testEnrollBiometricFaceViaFaceService() {
        User user = new User("john", "john@attendance.edu", "hash", Role.ROLE_STAFF, "+91 9988776655");
        StaffProfile profile = new StaffProfile(user, "EMP099", "John", "Doe",
                "john@attendance.edu", "+91 9988776655", "Computer Science", "Lecturer");
        profile.setId(299L);

        when(staffProfileRepository.findById(299L)).thenReturn(Optional.of(profile));
        when(biometricEnrollmentRepository.findByStaffProfileId(299L)).thenReturn(Optional.empty());
        when(secureAttendanceProperties.isEnabled()).thenReturn(true);

        java.util.List<Double> emb512 = new java.util.ArrayList<>(java.util.Collections.nCopies(512, 0.0));
        emb512.set(0, 0.6);
        emb512.set(1, 0.8);
        EmbedBatchResponse batchResp = new EmbedBatchResponse();
        batchResp.setValidCount(2);
        batchResp.setTotalCount(2);
        batchResp.setMeanEmbedding(emb512);
        when(faceClient.extractEmbeddingBatch(any(), eq("EMP099"))).thenReturn(batchResp);
        when(biometricService.enrollStaff(any())).thenThrow(new RuntimeException("Legacy port 8000 offline"));
        when(biometricEnrollmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var statusDto = staffService.enrollBiometricFace(299L, java.util.List.of(
                "data:image/jpeg;base64,c2FtcGxlMQ==",
                "data:image/jpeg;base64,c2FtcGxlMg=="
        ));

        assertEquals(com.attendance.entity.EnrollmentStatus.ENROLLED, statusDto.getStatus());
        assertEquals(2, statusDto.getTotalSamples());
        verify(faceClient).extractEmbeddingBatch(any(), eq("EMP099"));
        verify(biometricEnrollmentRepository).save(argThat(be ->
                be.getFaceEmbeddingJson() != null && be.getFaceEmbeddingJson().contains("0.6")
        ));
    }

    @Test
    @DisplayName("Persists multiple per-image FaceTemplates with filenames and cleans up local images on DB failure")
    void testMultiEmbeddingPersistenceAndDbFailureRollback() {
        User user = new User("john", "john@attendance.edu", "hash", Role.ROLE_STAFF, "+91 9988776655");
        StaffProfile profile = new StaffProfile(user, "EMP099", "John", "Doe",
                "john@attendance.edu", "+91 9988776655", "Computer Science", "Lecturer");
        profile.setId(299L);

        com.attendance.repository.FaceTemplateRepository faceTemplateRepo = mock(com.attendance.repository.FaceTemplateRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(staffService, "faceTemplateRepository", faceTemplateRepo);

        when(staffProfileRepository.findById(299L)).thenReturn(Optional.of(profile));
        when(biometricEnrollmentRepository.findByStaffProfileId(299L)).thenReturn(Optional.empty());
        when(secureAttendanceProperties.isEnabled()).thenReturn(true);

        java.util.List<Double> emb512 = new java.util.ArrayList<>(java.util.Collections.nCopies(512, 0.0));
        emb512.set(0, 1.0);
        var item1 = new com.attendance.secure.dto.FaceClientDtos.EmbedBatchItemResult();
        item1.setSavedFilename("image_001.jpg");
        item1.setHasEmbedding(true);
        item1.setEmbedding(emb512);
        var item2 = new com.attendance.secure.dto.FaceClientDtos.EmbedBatchItemResult();
        item2.setSavedFilename("image_002.jpg");
        item2.setHasEmbedding(true);
        item2.setEmbedding(emb512);

        EmbedBatchResponse batchResp = new EmbedBatchResponse();
        batchResp.setValidCount(2);
        batchResp.setTotalCount(2);
        batchResp.setMeanEmbedding(emb512);
        batchResp.setResults(java.util.List.of(item1, item2));

        when(faceClient.extractEmbeddingBatch(any(), eq("EMP099"))).thenReturn(batchResp);
        when(biometricEnrollmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Happy path: persists 2 per-image templates + MEAN_ENROLLED
        var ok = staffService.enrollBiometricFace(299L, java.util.List.of(
                "data:image/jpeg;base64,c2FtcGxlMQ==",
                "data:image/jpeg;base64,c2FtcGxlMg=="
        ));
        assertEquals(com.attendance.entity.EnrollmentStatus.ENROLLED, ok.getStatus());
        verify(faceTemplateRepo).saveAll(argThat(list -> {
            int count = 0;
            for (var ft : list) {
                count++;
                assertNotNull(ft.getImageFilename());
            }
            return count == 2;
        }));

        // 2. DB failure rollback: calls faceClient.deleteBiometrics("EMP099")
        doThrow(new RuntimeException("DB constraint error")).when(faceTemplateRepo).saveAll(any());
        assertThrows(RuntimeException.class, () -> staffService.enrollBiometricFace(299L, java.util.List.of(
                "data:image/jpeg;base64,c2FtcGxlMQ==",
                "data:image/jpeg;base64,c2FtcGxlMg=="
        )));
        verify(faceClient).deleteBiometrics("EMP099");
    }

    @Test
    @DisplayName("Appends new embeddings without deleting existing ones, updates totalSamples cumulatively, and skips training when 0 valid images")
    void testIncrementalEmbeddingPersistenceAndConditionalRetrain() {
        User user = new User("john", "john@attendance.edu", "hash", Role.ROLE_STAFF, "+91 9988776655");
        StaffProfile profile = new StaffProfile(user, "EMP099", "John", "Doe",
                "john@attendance.edu", "+91 9988776655", "Computer Science", "Lecturer");
        profile.setId(299L);

        com.attendance.repository.FaceTemplateRepository faceTemplateRepo = mock(com.attendance.repository.FaceTemplateRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(staffService, "faceTemplateRepository", faceTemplateRepo);

        when(staffProfileRepository.findById(299L)).thenReturn(Optional.of(profile));
        var existingEnrollment = new com.attendance.entity.BiometricEnrollment(
                profile, com.attendance.entity.EnrollmentStatus.ENROLLED, "facenet-vggface2-v2", 2);
        when(biometricEnrollmentRepository.findByStaffProfileId(299L)).thenReturn(Optional.of(existingEnrollment));
        when(secureAttendanceProperties.isEnabled()).thenReturn(true);

        java.util.List<Double> emb512 = new java.util.ArrayList<>(java.util.Collections.nCopies(512, 0.0));
        emb512.set(0, 1.0);
        String embJson = "[" + emb512.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")) + "]";

        var existing1 = new com.attendance.entity.FaceTemplate(profile, "IMG_1", "image_001.jpg", embJson, 1.0, "facenet-vggface2-v2");
        var existing2 = new com.attendance.entity.FaceTemplate(profile, "IMG_2", "image_002.jpg", embJson, 1.0, "facenet-vggface2-v2");
        var newItem3 = new com.attendance.secure.dto.FaceClientDtos.EmbedBatchItemResult();
        newItem3.setSavedFilename("image_003.jpg");
        newItem3.setHasEmbedding(true);
        newItem3.setEmbedding(emb512);

        EmbedBatchResponse batchResp = new EmbedBatchResponse();
        batchResp.setValidCount(1);
        batchResp.setTotalCount(1);
        batchResp.setMeanEmbedding(emb512);
        batchResp.setResults(java.util.List.of(newItem3));

        when(faceTemplateRepo.countByStaffProfileIdAndActiveTrueAndImageFilenameIsNotNull(299L)).thenReturn(2L);
        when(faceClient.extractEmbeddingBatch(any(), eq("EMP099"))).thenReturn(batchResp);
        when(faceTemplateRepo.findByStaffProfileIdAndActiveTrueAndImageFilenameIsNotNullOrderByIdAsc(299L))
                .thenReturn(java.util.List.of(
                        existing1,
                        existing2,
                        new com.attendance.entity.FaceTemplate(profile, "IMG_3", "image_003.jpg", embJson, 1.0, "facenet-vggface2-v2")
                ));
        when(biometricEnrollmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Adding 1 new image to 2 existing -> never deletes existing templates, updates totalSamples to 3, trains model
        var status = staffService.enrollBiometricFace(299L, java.util.List.of("data:image/jpeg;base64,c2FtcGxlMw=="));
        assertEquals(3, status.getTotalSamples());
        verify(faceTemplateRepo, never()).deleteByStaffProfileId(299L);
        verify(biometricService, times(1)).enrollStaff(any());

        // 2. When faceClient finds 0 valid frames -> throws and does NOT retrain model
        EmbedBatchResponse emptyResp = new EmbedBatchResponse();
        emptyResp.setValidCount(0);
        emptyResp.setTotalCount(1);
        emptyResp.setResults(java.util.List.of());
        when(faceClient.extractEmbeddingBatch(any(), eq("EMP099"))).thenReturn(emptyResp);

        assertThrows(com.attendance.exception.BiometricVerificationException.class,
                () -> staffService.enrollBiometricFace(299L, java.util.List.of("data:image/jpeg;base64,c2FtcGxlNA==")));
        verify(biometricService, times(1)).enrollStaff(any()); // still 1 call, not 2
    }
}

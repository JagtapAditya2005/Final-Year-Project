package com.attendance.service;

import com.attendance.config.UserPrincipal;
import com.attendance.dto.AttendanceDtos.MarkAttendanceRequest;
import com.attendance.dto.AttendanceDtos.AttendanceResponseDto;
import com.attendance.dto.BiometricDtos.BiometricVerifyRequest;
import com.attendance.dto.BiometricDtos.BiometricVerifyResponse;
import com.attendance.entity.*;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.BiometricVerificationException;
import com.attendance.exception.ConflictException;
import com.attendance.exception.GeofenceException;
import com.attendance.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceProcessingServiceTest {

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;
    @Mock
    private AttendanceSessionRepository attendanceSessionRepository;
    @Mock
    private StaffProfileRepository staffProfileRepository;
    @Mock
    private VerificationAttemptRepository verificationAttemptRepository;
    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private BiometricService biometricService;

    @InjectMocks
    private AttendanceProcessingService attendanceProcessingService;

    private User testUser;
    private StaffProfile testStaff;
    private AttendanceSession testSession;
    private UserPrincipal principal;
    private MarkAttendanceRequest validRequest;

    @BeforeEach
    void setUp() {
        testUser = new User("aditya", "aditya@attendance.edu", "hashed_pwd", Role.ROLE_STAFF, "+919876543210");
        testUser.setId(10L);

        testStaff = new StaffProfile(testUser, "EMP001", "Aditya", "Patil", "aditya@attendance.edu",
                "+919876543210", "Computer Engineering", "Assistant Professor");
        testStaff.setId(100L);

        testSession = new AttendanceSession(
                "Morning Shift", "Test Session",
                OffsetDateTime.now().minusHours(1),
                OffsetDateTime.now().plusHours(2),
                18.520430, 73.856744, 250.0,
                SessionStatus.ACTIVE, testUser
        );
        testSession.setId(50L);

        principal = new UserPrincipal(testUser, testStaff);

        validRequest = new MarkAttendanceRequest();
        validRequest.setSessionId(50L);
        validRequest.setLatitude(18.520430); // Exactly at campus
        validRequest.setLongitude(73.856744);
        validRequest.setAccuracyMeters(12.0);
        validRequest.setImageBase64(Base64.getEncoder().encodeToString(new byte[]{1, 2, 3, 4, 5}));
        validRequest.setChallengeNonce("nonce-12345");
        validRequest.setDeviceInfo("Chrome Browser on Windows");
    }

    @Test
    @DisplayName("Should successfully mark attendance when geofence and biometrics pass")
    void testMarkAttendanceSuccess() {
        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));
        when(attendanceRecordRepository.findBySessionIdAndStaffProfileId(50L, 100L)).thenReturn(Optional.empty());

        BiometricVerifyResponse bioResponse = new BiometricVerifyResponse();
        bioResponse.setSuccess(true);
        bioResponse.setMatch(true);
        bioResponse.setVerifiedStaffId("EMP001");
        bioResponse.setVerifiedStaffName("Aditya");
        bioResponse.setConfidence(0.95);
        bioResponse.setLivenessPassed(true);

        when(biometricService.verifyStaffIdentity(any(BiometricVerifyRequest.class))).thenReturn(bioResponse);

        AttendanceRecord savedRecord = new AttendanceRecord(
                testSession, testStaff, 0.0, 0.95, "BIOMETRIC_GEOFENCE", "127.0.0.1", "Chrome"
        );
        savedRecord.setId(1001L);
        when(attendanceRecordRepository.saveAndFlush(any(AttendanceRecord.class))).thenReturn(savedRecord);

        AttendanceResponseDto result = attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1");

        assertNotNull(result);
        assertEquals(1001L, result.getId());
        assertEquals("EMP001", result.getStaffCode());
        assertEquals(AttendanceStatus.PRESENT, result.getStatus());
        verify(attendanceRecordRepository).saveAndFlush(any(AttendanceRecord.class));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Should update existing default ABSENT record to PRESENT upon check-in")
    void testMarkAttendanceUpdatesExistingAbsentRecord() {
        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));

        AttendanceRecord absentRecord = AttendanceRecord.createDefaultAbsent(testSession, testStaff);
        absentRecord.setId(555L);
        when(attendanceRecordRepository.findBySessionIdAndStaffProfileId(50L, 100L)).thenReturn(Optional.of(absentRecord));

        BiometricVerifyResponse bioResponse = new BiometricVerifyResponse();
        bioResponse.setSuccess(true);
        bioResponse.setMatch(true);
        bioResponse.setVerifiedStaffId("EMP001");
        bioResponse.setVerifiedStaffName("Aditya");
        bioResponse.setConfidence(0.92);
        bioResponse.setLivenessPassed(true);

        when(biometricService.verifyStaffIdentity(any(BiometricVerifyRequest.class))).thenReturn(bioResponse);

        when(attendanceRecordRepository.saveAndFlush(any(AttendanceRecord.class))).thenAnswer(invocation -> {
            AttendanceRecord r = invocation.getArgument(0);
            return r;
        });

        AttendanceResponseDto result = attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1");

        assertNotNull(result);
        assertEquals(555L, result.getId());
        assertEquals(AttendanceStatus.PRESENT, result.getStatus());
        assertEquals(0.92, result.getConfidenceScore());
    }

    @Test
    @DisplayName("Should reject attendance when department does not match session restriction")
    void testMarkAttendanceDepartmentMismatchThrowsException() {
        testSession.setDepartment("Mechanical Engineering");

        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1"));
        assertTrue(ex.getMessage().contains("Mechanical Engineering"));
        verify(biometricService, never()).verifyStaffIdentity(any());
        verify(attendanceRecordRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Should allow attendance within radius without accuracy checks")
    void testMarkAttendanceAllowsAnyAccuracyWithinRadius() {
        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));
        when(attendanceRecordRepository.findBySessionIdAndStaffProfileId(50L, 100L)).thenReturn(Optional.empty());

        BiometricVerifyResponse bioResponse = new BiometricVerifyResponse();
        bioResponse.setSuccess(true);
        bioResponse.setMatch(true);
        bioResponse.setVerifiedStaffId("EMP001");
        bioResponse.setVerifiedStaffName("Aditya");
        bioResponse.setConfidence(0.95);
        bioResponse.setLivenessPassed(true);
        when(biometricService.verifyStaffIdentity(any(BiometricVerifyRequest.class))).thenReturn(bioResponse);
        when(attendanceRecordRepository.saveAndFlush(any(AttendanceRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        AttendanceResponseDto result = attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1");
        assertEquals(AttendanceStatus.PRESENT, result.getStatus());
    }

    @Test
    @DisplayName("Should reject attendance when user is outside geofence radius")
    void testMarkAttendanceOutsideGeofenceThrowsException() {
        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));
        when(attendanceRecordRepository.findBySessionIdAndStaffProfileId(50L, 100L)).thenReturn(Optional.empty());

        // Position coordinates 5 km away
        validRequest.setLatitude(18.570430);
        validRequest.setLongitude(73.906744);

        assertThrows(GeofenceException.class, () ->
                attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1"));

        verify(biometricService, never()).verifyStaffIdentity(any());
        verify(attendanceRecordRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Should reject attendance when biometric face does not match")
    void testMarkAttendanceBiometricMismatchThrowsException() {
        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));
        when(attendanceRecordRepository.findBySessionIdAndStaffProfileId(50L, 100L)).thenReturn(Optional.empty());

        BiometricVerifyResponse bioResponse = new BiometricVerifyResponse();
        bioResponse.setSuccess(true);
        bioResponse.setMatch(false);
        bioResponse.setConfidence(0.20);
        bioResponse.setMessage("Unknown face rejected");

        when(biometricService.verifyStaffIdentity(any(BiometricVerifyRequest.class))).thenReturn(bioResponse);

        assertThrows(BiometricVerificationException.class, () ->
                attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1"));

        verify(attendanceRecordRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Should reject duplicate attendance for the same session when already PRESENT")
    void testMarkAttendanceDuplicateThrowsConflictException() {
        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));

        AttendanceRecord alreadyPresent = new AttendanceRecord(
                testSession, testStaff, 10.0, 0.95, "BIOMETRIC_GEOFENCE", "127.0.0.1", "Chrome"
        );
        when(attendanceRecordRepository.findBySessionIdAndStaffProfileId(50L, 100L)).thenReturn(Optional.of(alreadyPresent));

        assertThrows(ConflictException.class, () ->
                attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1"));

        verify(biometricService, never()).verifyStaffIdentity(any());
    }

    @Test
    @DisplayName("Should reject attendance when session has expired or is closed")
    void testMarkAttendanceExpiredSessionThrowsBadRequestException() {
        testSession.setStatus(SessionStatus.CLOSED);

        when(staffProfileRepository.findById(100L)).thenReturn(Optional.of(testStaff));
        when(attendanceSessionRepository.findById(50L)).thenReturn(Optional.of(testSession));

        assertThrows(BadRequestException.class, () ->
                attendanceProcessingService.markAttendance(validRequest, principal, "127.0.0.1"));
    }
}

package com.attendance.service;

import com.attendance.dto.SessionDtos.CreateSessionRequest;
import com.attendance.dto.SessionDtos.SessionResponseDto;
import com.attendance.entity.AttendanceSession;
import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.exception.BadRequestException;
import com.attendance.repository.AttendancePolicyRepository;
import com.attendance.repository.AttendanceRecordRepository;
import com.attendance.repository.AttendanceSessionRepository;
import com.attendance.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceSessionServiceTest {

    @Mock
    private AttendanceSessionRepository sessionRepository;
    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;
    @Mock
    private StaffProfileRepository staffProfileRepository;
    @Mock
    private AttendancePolicyRepository attendancePolicyRepository;

    @InjectMocks
    private AttendanceSessionService sessionService;

    private User adminUser;
    private CreateSessionRequest request;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(sessionService, "attendancePolicyRepository", attendancePolicyRepository);

        adminUser = new User("admin", "admin@attendance.edu", "hashed", Role.ROLE_ADMIN, "+919000000001");
        adminUser.setId(1L);

        request = new CreateSessionRequest();
        request.setName("Morning Session");
        request.setDescription("Geofenced test session");
        request.setStartTime(OffsetDateTime.now().plusMinutes(5));
        request.setEndTime(OffsetDateTime.now().plusHours(4));
        request.setCenterLatitude(18.740579);
        request.setCenterLongitude(73.872428);
        request.setPermittedRadiusMeters(250.0);
    }

    @Test
    @DisplayName("Creates geofenced session with coordinates, radius, and capture timestamp")
    void testCreateSessionSuccess() {
        OffsetDateTime capturedAt = OffsetDateTime.now().minusSeconds(3);
        request.setLocationCapturedAt(capturedAt);

        when(sessionRepository.save(any(AttendanceSession.class))).thenAnswer(inv -> {
            AttendanceSession s = inv.getArgument(0);
            s.setId(101L);
            return s;
        });

        SessionResponseDto res = sessionService.createSession(request, adminUser);

        assertNotNull(res);
        assertEquals(18.740579, res.getCenterLatitude());
        assertEquals(73.872428, res.getCenterLongitude());
        assertEquals(250.0, res.getPermittedRadiusMeters());
        assertEquals(capturedAt, res.getLocationCapturedAt());
        assertFalse(res.isAccuracyWarning());
        verify(sessionRepository).save(any(AttendanceSession.class));
    }

    @Test
    @DisplayName("Rejects session with permitted radius below 5m")
    void testCreateSessionRejectsSmallRadius() {
        request.setPermittedRadiusMeters(2.0);
        assertThrows(BadRequestException.class, () -> sessionService.createSession(request, adminUser));
        verify(sessionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rejects session when start time is not before end time")
    void testCreateSessionRejectsInvalidTimeRange() {
        request.setEndTime(request.getStartTime().minusMinutes(10));
        assertThrows(BadRequestException.class, () -> sessionService.createSession(request, adminUser));
        verify(sessionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Counts PRESENT, MANUALLY_VERIFIED, and HALF_DAY records in session attendeesCount")
    void testAttendeesCountIncludesHalfDay() {
        when(attendanceRecordRepository.countBySessionIdAndStatusIn(
                eq(101L),
                argThat(list -> list.contains(com.attendance.entity.AttendanceStatus.PRESENT)
                        && list.contains(com.attendance.entity.AttendanceStatus.MANUALLY_VERIFIED)
                        && list.contains(com.attendance.entity.AttendanceStatus.HALF_DAY))
        )).thenReturn(1L);

        when(sessionRepository.save(any(AttendanceSession.class))).thenAnswer(inv -> {
            AttendanceSession s = inv.getArgument(0);
            s.setId(101L);
            return s;
        });

        SessionResponseDto res = sessionService.createSession(request, adminUser);
        assertEquals(1L, res.getAttendeesCount());
    }
}

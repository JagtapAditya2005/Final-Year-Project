package com.attendance.service;

import com.attendance.config.UserPrincipal;
import com.attendance.dto.DashboardDtos.DashboardSummaryDto;
import com.attendance.dto.DashboardDtos.DepartmentStat;
import com.attendance.dto.DashboardDtos.StaffDashboardSummaryDto;
import com.attendance.dto.DashboardDtos.WeeklyDayStat;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.EnrollmentStatus;
import com.attendance.entity.SessionStatus;
import com.attendance.entity.StaffProfile;
import com.attendance.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DashboardService {

    private final StaffProfileRepository staffProfileRepository;
    private final BiometricEnrollmentRepository biometricEnrollmentRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final VerificationAttemptRepository verificationAttemptRepository;

    public DashboardService(
            StaffProfileRepository staffProfileRepository,
            BiometricEnrollmentRepository biometricEnrollmentRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            VerificationAttemptRepository verificationAttemptRepository) {
        this.staffProfileRepository = staffProfileRepository;
        this.biometricEnrollmentRepository = biometricEnrollmentRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.verificationAttemptRepository = verificationAttemptRepository;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryDto getSummary() {
        DashboardSummaryDto dto = new DashboardSummaryDto();

        long totalStaff = staffProfileRepository.count();
        dto.setTotalStaff(totalStaff);

        long enrolledStaff = biometricEnrollmentRepository.countByStatus(EnrollmentStatus.ENROLLED);
        dto.setEnrolledStaff(enrolledStaff);

        OffsetDateTime now = OffsetDateTime.now();
        long activeSessions = attendanceSessionRepository.findActiveSessionsAt(now).size();
        dto.setActiveSessionsCount(activeSessions);

        ZoneId localZone = ZoneId.systemDefault();
        OffsetDateTime startOfDay = LocalDate.now(localZone).atStartOfDay(localZone).toOffsetDateTime();
        OffsetDateTime endOfDay = LocalDate.now(localZone).atTime(LocalTime.MAX).atZone(localZone).toOffsetDateTime();

        long attendanceToday = attendanceRecordRepository.countTodayRecords(startOfDay, endOfDay);
        dto.setAttendanceTodayCount(attendanceToday);
        dto.setPresentTodayCount(attendanceToday);

        long absentToday = attendanceRecordRepository.countTodayAbsentRecords(startOfDay, endOfDay);
        if (absentToday == 0 && totalStaff > attendanceToday) {
            absentToday = totalStaff - attendanceToday;
        }
        dto.setAbsentTodayCount(absentToday);

        double rate = (totalStaff > 0) ? ((double) attendanceToday / totalStaff) * 100.0 : 0.0;
        dto.setAttendanceRatePercent(Math.round(rate * 10.0) / 10.0);

        long successAttempts = verificationAttemptRepository.countBySuccess(true);
        long failAttempts = verificationAttemptRepository.countBySuccess(false);
        dto.setSuccessfulVerifications(successAttempts);
        dto.setFailedVerifications(failAttempts);

        // Department breakdown with actual department totals
        Map<String, Long> deptTotals = new LinkedHashMap<>();
        for (StaffProfile sp : staffProfileRepository.findAll()) {
            if (sp.isActive() && sp.getDepartment() != null && !sp.getDepartment().isBlank()) {
                deptTotals.merge(sp.getDepartment(), 1L, Long::sum);
            }
        }
        Map<String, Long> deptPresent = new LinkedHashMap<>();
        for (Object[] row : attendanceRecordRepository.countDepartmentAttendanceToday(startOfDay, endOfDay)) {
            if (row[0] != null) {
                deptPresent.put((String) row[0], row[1] != null ? (Long) row[1] : 0L);
            }
        }
        Set<String> allDepts = new LinkedHashSet<>(deptTotals.keySet());
        allDepts.addAll(deptPresent.keySet());
        List<DepartmentStat> deptStats = new ArrayList<>();
        for (String deptName : allDepts) {
            long deptTotal = deptTotals.getOrDefault(deptName, 0L);
            long present = deptPresent.getOrDefault(deptName, 0L);
            double pct = deptTotal > 0 ? Math.min(100.0, Math.round(((double) present / deptTotal) * 1000.0) / 10.0) : 0.0;
            deptStats.add(new DepartmentStat(deptName, deptTotal, present, pct));
        }
        dto.setDepartmentStats(deptStats);

        // Weekly report analysis for last 7 days (including today)
        List<WeeklyDayStat> weeklyStats = new ArrayList<>();
        LocalDate today = LocalDate.now(localZone);
        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("EEE");
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("d MMM");
        DateTimeFormatter isoFormatter = DateTimeFormatter.ISO_LOCAL_DATE;

        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            OffsetDateTime dayStart = d.atStartOfDay(localZone).toOffsetDateTime();
            OffsetDateTime dayEnd = d.atTime(LocalTime.MAX).atZone(localZone).toOffsetDateTime();

            long dayPresent = attendanceRecordRepository.countTodayRecords(dayStart, dayEnd);
            long dayAbsent = attendanceRecordRepository.countTodayAbsentRecords(dayStart, dayEnd);
            if (dayAbsent == 0 && dayPresent > 0 && totalStaff > dayPresent) {
                dayAbsent = totalStaff - dayPresent;
            }
            double dayRate = (dayPresent + dayAbsent > 0)
                    ? Math.round(((double) dayPresent / (dayPresent + dayAbsent)) * 1000.0) / 10.0
                    : 0.0;

            weeklyStats.add(new WeeklyDayStat(
                    d.format(dayFormatter),
                    d.format(isoFormatter),
                    d.format(dateFormatter),
                    dayPresent,
                    dayAbsent,
                    dayRate
            ));
        }
        dto.setWeeklyStats(weeklyStats);

        return dto;
    }

    @Transactional(readOnly = true)
    public StaffDashboardSummaryDto getStaffSummary(UserPrincipal principal) {
        StaffDashboardSummaryDto dto = new StaffDashboardSummaryDto();
        if (principal == null) {
            return dto;
        }

        Long profileId = principal.getStaffProfileId();
        if (profileId == null && principal.getUserId() != null) {
            StaffProfile p = staffProfileRepository.findByUserId(principal.getUserId()).orElse(null);
            if (p != null) {
                profileId = p.getId();
            }
        }

        if (profileId == null) {
            dto.setFullName(principal.getFullName() != null ? principal.getFullName() : principal.getUsername());
            dto.setStaffCode(principal.getStaffCode() != null ? principal.getStaffCode() : "N/A");
            dto.setDepartment("General");
            dto.setDesignation("Faculty");
            dto.setBiometricEnrolled(false);
            dto.setWeeklyHistory(new ArrayList<>());
            return dto;
        }

        StaffProfile profile = staffProfileRepository.findById(profileId).orElse(null);
        if (profile == null) {
            return dto;
        }

        dto.setStaffCode(profile.getStaffCode());
        dto.setFullName(profile.getFullName());
        dto.setDepartment(profile.getDepartment());
        dto.setDesignation(profile.getDesignation());

        boolean enrolled = biometricEnrollmentRepository.findByStaffProfileId(profile.getId())
                .map(b -> b.getStatus() == EnrollmentStatus.ENROLLED)
                .orElse(false);
        dto.setBiometricEnrolled(enrolled);

        long presentCount = attendanceRecordRepository.countPresentByStaffProfileId(profile.getId());
        long absentCount = attendanceRecordRepository.countAbsentByStaffProfileId(profile.getId());
        long totalSessions = attendanceRecordRepository.countByStaffProfileId(profile.getId());
        if (totalSessions == 0) {
            totalSessions = presentCount + absentCount;
        }
        dto.setPresentCount(presentCount);
        dto.setAbsentCount(absentCount);
        dto.setTotalSessions(totalSessions);

        double rate = totalSessions > 0 ? Math.round(((double) presentCount / totalSessions) * 1000.0) / 10.0 : 0.0;
        dto.setAttendancePercentage(rate);

        // Weekly history for staff (last 7 days)
        ZoneId localZone = ZoneId.systemDefault();
        List<WeeklyDayStat> staffWeekly = new ArrayList<>();
        LocalDate today = LocalDate.now(localZone);
        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("EEE");
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("d MMM");
        DateTimeFormatter isoFormatter = DateTimeFormatter.ISO_LOCAL_DATE;

        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            OffsetDateTime dayStart = d.atStartOfDay(localZone).toOffsetDateTime();
            OffsetDateTime dayEnd = d.atTime(LocalTime.MAX).atZone(localZone).toOffsetDateTime();

            long pCount = attendanceRecordRepository.countStaffDayRecords(
                    profile.getId(),
                    dayStart,
                    dayEnd,
                    List.of(AttendanceStatus.PRESENT, AttendanceStatus.MANUALLY_VERIFIED, AttendanceStatus.HALF_DAY)
            );
            long aCount = attendanceRecordRepository.countStaffDayRecords(
                    profile.getId(),
                    dayStart,
                    dayEnd,
                    List.of(AttendanceStatus.ABSENT)
            );

            staffWeekly.add(new WeeklyDayStat(
                    d.format(dayFormatter),
                    d.format(isoFormatter),
                    d.format(dateFormatter),
                    pCount,
                    aCount,
                    (pCount + aCount > 0) ? Math.round(((double) pCount / (pCount + aCount)) * 1000.0) / 10.0 : 0.0
            ));
        }
        dto.setWeeklyHistory(staffWeekly);

        return dto;
    }
}

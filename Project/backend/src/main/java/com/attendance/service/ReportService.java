package com.attendance.service;

import com.attendance.entity.AttendanceRecord;
import com.attendance.entity.AttendanceStatus;
import com.attendance.repository.AttendanceRecordRepository;
import com.attendance.repository.AttendanceRecordSpecification;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class ReportService {

    private final AttendanceRecordRepository attendanceRecordRepository;

    public ReportService(AttendanceRecordRepository attendanceRecordRepository) {
        this.attendanceRecordRepository = attendanceRecordRepository;
    }

    @Transactional(readOnly = true)
    public byte[] generateAttendanceCsv(Long sessionId, Long staffProfileId, String staffSearch, String department,
                                        AttendanceStatus status, OffsetDateTime fromTime, OffsetDateTime toTime) throws IOException {

        Specification<AttendanceRecord> spec = AttendanceRecordSpecification.filter(
                sessionId, staffProfileId, staffSearch, department, status, fromTime, toTime
        );
        List<AttendanceRecord> records = attendanceRecordRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "markedAt"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (CSVPrinter printer = new CSVPrinter(new OutputStreamWriter(out, StandardCharsets.UTF_8),
                CSVFormat.DEFAULT.builder()
                        .setHeader("Record ID", "Session Name", "Staff Code", "Staff Name", "Department",
                                   "Designation", "Check-In At", "Check-Out At", "Worked Minutes", "Late", "Half Day",
                                   "Status", "Distance (m)", "Confidence", "Verification Method",
                                   "Manually Corrected", "Correction Reason")
                        .build())) {

            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

            for (AttendanceRecord r : records) {
                printer.printRecord(
                        r.getId(),
                        sanitizeCsvCell(r.getSession().getName()),
                        sanitizeCsvCell(r.getStaffProfile().getStaffCode()),
                        sanitizeCsvCell(r.getStaffProfile().getFullName()),
                        sanitizeCsvCell(r.getStaffProfile().getDepartment()),
                        sanitizeCsvCell(r.getStaffProfile().getDesignation()),
                        r.getMarkedAt().format(formatter),
                        r.getCheckOutAt() != null ? r.getCheckOutAt().format(formatter) : "",
                        r.getWorkedMinutes() != null ? r.getWorkedMinutes() : "",
                        r.isLate() ? "YES" : "NO",
                        r.isHalfDay() ? "YES" : "NO",
                        r.getStatus().name(),
                        r.getDistanceMeters() != null ? String.format("%.1f", r.getDistanceMeters()) : "N/A",
                        r.getConfidenceScore() != null ? String.format("%.4f", r.getConfidenceScore()) : "N/A",
                        sanitizeCsvCell(r.getVerificationMethod()),
                        r.isCorrected() ? "YES" : "NO",
                        sanitizeCsvCell(r.getCorrectionReason())
                );
            }
            printer.flush();
        }

        return out.toByteArray();
    }

    private String sanitizeCsvCell(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        if (!trimmed.isEmpty()) {
            char first = trimmed.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                return "'" + trimmed;
            }
        }
        return trimmed;
    }

    @Transactional(readOnly = true)
    public byte[] generateAttendanceCsv(Long sessionId, Long staffProfileId, String department,
                                        AttendanceStatus status, OffsetDateTime fromTime, OffsetDateTime toTime) throws IOException {
        return generateAttendanceCsv(sessionId, staffProfileId, null, department, status, fromTime, toTime);
    }
}

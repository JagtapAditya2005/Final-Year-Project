package com.attendance.service;

import com.attendance.entity.*;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

@Service
public class SalaryService {
    private final SalaryStructureRepository structureRepository;
    private final SalaryDeductionRepository deductionRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendancePolicyService policyService;
    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SalaryService(
            SalaryStructureRepository structureRepository,
            SalaryDeductionRepository deductionRepository,
            StaffProfileRepository staffProfileRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            LeaveRequestRepository leaveRequestRepository,
            AttendancePolicyService policyService,
            AuditLogRepository auditLogRepository) {
        this.structureRepository = structureRepository;
        this.deductionRepository = deductionRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.policyService = policyService;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllSalaryStructures() {
        List<StaffProfile> staffList = staffProfileRepository.findAll();
        List<Map<String, Object>> result = new ArrayList<>();
        for (StaffProfile sp : staffList) {
            SalaryStructure ss = structureRepository.findByStaffProfileId(sp.getId()).orElse(null);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("staffProfileId", sp.getId());
            m.put("staffCode", sp.getStaffCode());
            m.put("staffName", sp.getFullName());
            m.put("department", sp.getDepartment());
            m.put("monthlyBasicSalary", ss != null ? ss.getMonthlyBasicSalary() : new BigDecimal("50000.00"));
            m.put("allowances", ss != null ? ss.getAllowances() : new BigDecimal("10000.00"));
            m.put("grossSalary", ss != null ? ss.getGrossSalary() : new BigDecimal("60000.00"));
            m.put("effectiveFrom", ss != null ? ss.getEffectiveFrom() : LocalDate.now());
            result.add(m);
        }
        return result;
    }

    @Transactional
    public Map<String, Object> upsertSalaryStructure(
            Long staffProfileId, BigDecimal monthlyBasicSalary, BigDecimal allowances, LocalDate effectiveFrom, User actor) {
        if (monthlyBasicSalary == null || monthlyBasicSalary.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Monthly basic salary must be non-negative.");
        }
        StaffProfile staff = staffProfileRepository.findById(staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found: " + staffProfileId));

        SalaryStructure ss = structureRepository.findByStaffProfileId(staff.getId())
                .orElseGet(SalaryStructure::new);
        ss.setStaffProfile(staff);
        ss.setMonthlyBasicSalary(monthlyBasicSalary.setScale(2, RoundingMode.HALF_UP));
        ss.setAllowances((allowances != null ? allowances : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP));
        ss.setEffectiveFrom(effectiveFrom != null ? effectiveFrom : LocalDate.now());
        ss = structureRepository.save(ss);

        auditLogRepository.save(new AuditLog(actor, "SALARY_STRUCTURE_UPDATED", "SalaryStructure",
                String.valueOf(ss.getId()),
                "Updated salary structure for " + staff.getStaffCode() + " gross=" + ss.getGrossSalary(), null));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("staffProfileId", staff.getId());
        res.put("staffCode", staff.getStaffCode());
        res.put("staffName", staff.getFullName());
        res.put("monthlyBasicSalary", ss.getMonthlyBasicSalary());
        res.put("allowances", ss.getAllowances());
        res.put("grossSalary", ss.getGrossSalary());
        res.put("effectiveFrom", ss.getEffectiveFrom());
        return res;
    }

    @Transactional
    public List<Map<String, Object>> calculateMonthlyDeductions(int year, int month, Long optionalStaffId, User actor) {
        if (month < 1 || month > 12) {
            throw new BadRequestException("Month must be between 1 and 12.");
        }
        AttendancePolicy policy = policyService.getActivePolicy();
        YearMonth ym = YearMonth.of(year, month);
        ZoneId zone = ZoneId.systemDefault();
        OffsetDateTime startOfMonth = ym.atDay(1).atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime endOfMonth = ym.atEndOfMonth().atTime(LocalTime.MAX).atZone(zone).toOffsetDateTime();

        List<StaffProfile> targets = optionalStaffId != null
                ? List.of(staffProfileRepository.findById(optionalStaffId)
                        .orElseThrow(() -> new ResourceNotFoundException("Staff not found: " + optionalStaffId)))
                : staffProfileRepository.findAll().stream().filter(StaffProfile::isActive).toList();

        List<Map<String, Object>> out = new ArrayList<>();
        for (StaffProfile sp : targets) {
            out.add(calculateForStaff(sp, year, month, ym, startOfMonth, endOfMonth, policy, actor));
        }
        return out;
    }

    private Map<String, Object> calculateForStaff(
            StaffProfile staff, int year, int month, YearMonth ym,
            OffsetDateTime startOfMonth, OffsetDateTime endOfMonth,
            AttendancePolicy policy, User actor) {
        SalaryStructure ss = structureRepository.findByStaffProfileId(staff.getId())
                .orElseGet(() -> {
                    SalaryStructure def = new SalaryStructure();
                    def.setStaffProfile(staff);
                    return structureRepository.save(def);
                });

        List<AttendanceRecord> records = attendanceRecordRepository
                .findByStaffProfileIdAndMarkedAtBetweenOrderByMarkedAtDesc(staff.getId(), startOfMonth, endOfMonth);

        BigDecimal presentDays = BigDecimal.ZERO;
        int halfDays = 0;
        int lateCount = 0;
        BigDecimal absentDays = BigDecimal.ZERO;

        for (AttendanceRecord r : records) {
            switch (r.getStatus()) {
                case PRESENT, MANUALLY_VERIFIED, ON_DUTY, EXCUSED -> presentDays = presentDays.add(BigDecimal.ONE);
                case HALF_DAY -> halfDays++;
                case ABSENT -> absentDays = absentDays.add(BigDecimal.ONE);
                case ON_LEAVE -> {}
            }
            if (r.isLate()) lateCount++;
        }

        // Approved leaves overlapping this month
        List<LeaveRequest> leaves = leaveRequestRepository
                .findByStaffProfileIdAndStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        staff.getId(), "APPROVED", ym.atEndOfMonth(), ym.atDay(1));
        BigDecimal paidLeaveDays = BigDecimal.ZERO;
        BigDecimal unpaidLeaveDays = BigDecimal.ZERO;
        for (LeaveRequest lr : leaves) {
            if (lr.getLeaveType().isPaid()) {
                paidLeaveDays = paidLeaveDays.add(lr.getTotalDays());
            } else {
                unpaidLeaveDays = unpaidLeaveDays.add(lr.getTotalDays());
            }
        }

        int workingDays = Math.max(1, policy.getWorkingDaysPerMonth());
        BigDecimal gross = ss.getGrossSalary().setScale(2, RoundingMode.HALF_UP);
        BigDecimal perDayRate = gross.divide(BigDecimal.valueOf(workingDays), 4, RoundingMode.HALF_UP);

        int chargeableLates = Math.max(0, lateCount - policy.getLateGraceCountPerMonth());
        BigDecimal lateDed = policy.getLateDeductionPerInstance()
                .multiply(BigDecimal.valueOf(chargeableLates)).setScale(2, RoundingMode.HALF_UP);

        BigDecimal halfDayDed = perDayRate
                .multiply(policy.getHalfDayDeductionFactor())
                .multiply(BigDecimal.valueOf(halfDays)).setScale(2, RoundingMode.HALF_UP);

        BigDecimal unpaidLeaveDed = perDayRate
                .multiply(unpaidLeaveDays).setScale(2, RoundingMode.HALF_UP);

        BigDecimal absentDed = perDayRate
                .multiply(policy.getUnpaidAbsentDeductionFactor())
                .multiply(absentDays).setScale(2, RoundingMode.HALF_UP);

        BigDecimal totalDed = lateDed.add(halfDayDed).add(unpaidLeaveDed).add(absentDed).setScale(2, RoundingMode.HALF_UP);
        if (totalDed.compareTo(gross) > 0) {
            totalDed = gross;
        }
        BigDecimal netSalary = gross.subtract(totalDed).setScale(2, RoundingMode.HALF_UP);

        SalaryDeduction sd = deductionRepository
                .findByStaffProfileIdAndPayrollYearAndPayrollMonth(staff.getId(), year, month)
                .orElseGet(SalaryDeduction::new);
        sd.setStaffProfile(staff);
        sd.setPayrollYear(year);
        sd.setPayrollMonth(month);
        sd.setWorkingDays(workingDays);
        sd.setPresentDays(presentDays);
        sd.setPaidLeaveDays(paidLeaveDays);
        sd.setUnpaidLeaveDays(unpaidLeaveDays);
        sd.setHalfDays(halfDays);
        sd.setLateCount(lateCount);
        sd.setAbsentDays(absentDays);
        sd.setGrossSalary(gross);
        sd.setLateDeductionAmount(lateDed);
        sd.setHalfDayDeductionAmount(halfDayDed);
        sd.setAbsentDeductionAmount(absentDed);
        sd.setUnpaidLeaveDeductionAmount(unpaidLeaveDed);
        sd.setTotalDeduction(totalDed);
        sd.setNetSalary(netSalary);
        sd.setCalculatedByUserId(actor != null ? actor.getId() : null);
        sd.setCalculatedAt(OffsetDateTime.now());
        try {
            sd.setPolicySnapshot(objectMapper.writeValueAsString(Map.of(
                    "workingDaysPerMonth", workingDays,
                    "lateGraceCountPerMonth", policy.getLateGraceCountPerMonth(),
                    "lateDeductionPerInstance", policy.getLateDeductionPerInstance(),
                    "halfDayDeductionFactor", policy.getHalfDayDeductionFactor(),
                    "unpaidAbsentDeductionFactor", policy.getUnpaidAbsentDeductionFactor()
            )));
        } catch (Exception ignored) {
        }

        sd = deductionRepository.save(sd);

        auditLogRepository.save(new AuditLog(actor, "SALARY_DEDUCTION_CALCULATED", "SalaryDeduction",
                String.valueOf(sd.getId()),
                String.format("Calculated %d-%02d salary for %s: gross=%s deduction=%s net=%s",
                        year, month, staff.getStaffCode(), gross, totalDed, netSalary), null));

        return mapDeduction(sd);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getDeductionsForPeriod(int year, int month) {
        return deductionRepository.findByPayrollYearAndPayrollMonthOrderByStaffProfileStaffCodeAsc(year, month)
                .stream().map(this::mapDeduction).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getDeductionsForStaff(Long staffProfileId) {
        return deductionRepository.findByStaffProfileIdOrderByPayrollYearDescPayrollMonthDesc(staffProfileId)
                .stream().map(this::mapDeduction).toList();
    }

    private Map<String, Object> mapDeduction(SalaryDeduction s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("staffProfileId", s.getStaffProfile().getId());
        m.put("staffCode", s.getStaffProfile().getStaffCode());
        m.put("staffName", s.getStaffProfile().getFullName());
        m.put("department", s.getStaffProfile().getDepartment());
        m.put("payrollYear", s.getPayrollYear());
        m.put("payrollMonth", s.getPayrollMonth());
        m.put("workingDays", s.getWorkingDays());
        m.put("presentDays", s.getPresentDays());
        m.put("paidLeaveDays", s.getPaidLeaveDays());
        m.put("unpaidLeaveDays", s.getUnpaidLeaveDays());
        m.put("halfDays", s.getHalfDays());
        m.put("lateCount", s.getLateCount());
        m.put("absentDays", s.getAbsentDays());
        m.put("grossSalary", s.getGrossSalary());
        m.put("lateDeductionAmount", s.getLateDeductionAmount());
        m.put("halfDayDeductionAmount", s.getHalfDayDeductionAmount());
        m.put("absentDeductionAmount", s.getAbsentDeductionAmount());
        m.put("unpaidLeaveDeductionAmount", s.getUnpaidLeaveDeductionAmount());
        m.put("totalDeduction", s.getTotalDeduction());
        m.put("netSalary", s.getNetSalary());
        m.put("calculatedAt", s.getCalculatedAt());
        return m;
    }
}

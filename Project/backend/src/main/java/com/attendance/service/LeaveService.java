package com.attendance.service;

import com.attendance.entity.*;
import com.attendance.exception.BadRequestException;
import com.attendance.exception.ConflictException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class LeaveService {
    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final OnDutyRequestRepository onDutyRequestRepository;
    private final HolidayRepository holidayRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final AuditLogRepository auditLogRepository;

    public LeaveService(
            LeaveTypeRepository leaveTypeRepository,
            LeaveBalanceRepository leaveBalanceRepository,
            LeaveRequestRepository leaveRequestRepository,
            OnDutyRequestRepository onDutyRequestRepository,
            HolidayRepository holidayRepository,
            StaffProfileRepository staffProfileRepository,
            AuditLogRepository auditLogRepository) {
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.onDutyRequestRepository = onDutyRequestRepository;
        this.holidayRepository = holidayRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public List<LeaveType> getActiveLeaveTypes() {
        return leaveTypeRepository.findByActiveTrueOrderByIdAsc();
    }

    @Transactional
    public List<Map<String, Object>> getBalancesForStaff(Long staffProfileId, Integer yearOpt) {
        int year = yearOpt != null ? yearOpt : LocalDate.now().getYear();
        StaffProfile staff = staffProfileRepository.findById(staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found: " + staffProfileId));

        List<LeaveType> types = leaveTypeRepository.findByActiveTrueOrderByIdAsc();
        for (LeaveType lt : types) {
            if (leaveBalanceRepository.findByStaffProfileIdAndLeaveTypeIdAndLeaveYear(staff.getId(), lt.getId(), year).isEmpty()) {
                LeaveBalance lb = new LeaveBalance();
                lb.setStaffProfile(staff);
                lb.setLeaveType(lt);
                lb.setLeaveYear(year);
                BigDecimal q = BigDecimal.valueOf(lt.getAnnualQuota());
                lb.setAllocatedDays(q);
                lb.setUsedDays(BigDecimal.ZERO);
                lb.setRemainingDays(q);
                leaveBalanceRepository.save(lb);
            }
        }
        return leaveBalanceRepository.findByStaffProfileIdAndLeaveYearOrderByLeaveTypeIdAsc(staff.getId(), year)
                .stream().map(this::mapBalance).toList();
    }

    @Transactional
    public Map<String, Object> applyLeave(
            Long staffProfileId, String leaveTypeCode, LocalDate startDate, LocalDate endDate,
            boolean halfDay, String halfDaySession, String reason) {
        if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
            throw new BadRequestException("Valid startDate and endDate (end >= start) are required.");
        }
        if (halfDay && !startDate.equals(endDate)) {
            throw new BadRequestException("Half-day leave must be for a single calendar date.");
        }
        StaffProfile staff = staffProfileRepository.findById(staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found: " + staffProfileId));
        LeaveType lt = leaveTypeRepository.findByCodeIgnoreCase(leaveTypeCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Leave type not found: " + leaveTypeCode));
        if (halfDay && !lt.isAllowHalfDay()) {
            throw new BadRequestException("Half-day leave is not allowed for " + lt.getName());
        }

        // Overlap check against APPROVED / PENDING leaves
        List<LeaveRequest> overlapping = leaveRequestRepository
                .findByStaffProfileIdAndStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        staff.getId(), "APPROVED", endDate, startDate);
        if (!overlapping.isEmpty()) {
            throw new ConflictException("Leave dates overlap with an already approved leave request.");
        }

        BigDecimal totalDays = halfDay
                ? new BigDecimal("0.5")
                : BigDecimal.valueOf(ChronoUnit.DAYS.between(startDate, endDate) + 1);

        // Verify balance for paid quota leaves
        if (lt.isPaid() && lt.getAnnualQuota() > 0) {
            getBalancesForStaff(staff.getId(), startDate.getYear());
            LeaveBalance bal = leaveBalanceRepository
                    .findByStaffProfileIdAndLeaveTypeIdAndLeaveYear(staff.getId(), lt.getId(), startDate.getYear())
                    .orElseThrow(() -> new BadRequestException("Leave balance not initialized."));
            if (bal.getRemainingDays().compareTo(totalDays) < 0) {
                throw new BadRequestException(String.format(
                        "Insufficient %s balance. Remaining: %s days, Requested: %s days.",
                        lt.getName(), bal.getRemainingDays(), totalDays));
            }
        }

        LeaveRequest req = new LeaveRequest();
        req.setStaffProfile(staff);
        req.setLeaveType(lt);
        req.setStartDate(startDate);
        req.setEndDate(endDate);
        req.setTotalDays(totalDays);
        req.setHalfDay(halfDay);
        req.setHalfDaySession(halfDay ? (halfDaySession != null ? halfDaySession : "FIRST_HALF") : null);
        req.setReason(reason.trim());
        req.setStatus("PENDING");
        req = leaveRequestRepository.save(req);

        auditLogRepository.save(new AuditLog(staff.getUser(), "LEAVE_APPLIED", "LeaveRequest",
                String.valueOf(req.getId()),
                String.format("%s applied for %s (%s to %s, %s days)", staff.getStaffCode(), lt.getCode(), startDate, endDate, totalDays), null));

        return mapLeaveRequest(req);
    }

    @Transactional
    public Map<String, Object> decideLeave(Long requestId, boolean approve, String remarks, User reviewer) {
        LeaveRequest req = leaveRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found: " + requestId));
        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ConflictException("Leave request has already been processed (" + req.getStatus() + ").");
        }

        if (approve && req.getLeaveType().isPaid() && req.getLeaveType().getAnnualQuota() > 0) {
            int year = req.getStartDate().getYear();
            getBalancesForStaff(req.getStaffProfile().getId(), year);
            LeaveBalance bal = leaveBalanceRepository
                    .findByStaffProfileIdAndLeaveTypeIdAndLeaveYear(req.getStaffProfile().getId(), req.getLeaveType().getId(), year)
                    .orElseThrow(() -> new BadRequestException("Leave balance record missing."));
            if (bal.getRemainingDays().compareTo(req.getTotalDays()) < 0) {
                throw new BadRequestException("Insufficient leave balance to approve this request.");
            }
            bal.setUsedDays(bal.getUsedDays().add(req.getTotalDays()));
            bal.setRemainingDays(bal.getRemainingDays().subtract(req.getTotalDays()));
            leaveBalanceRepository.save(bal);
        }

        req.setStatus(approve ? "APPROVED" : "REJECTED");
        req.setReviewedBy(reviewer);
        req.setReviewRemarks(remarks);
        req.setReviewedAt(OffsetDateTime.now());
        req = leaveRequestRepository.save(req);

        auditLogRepository.save(new AuditLog(reviewer, approve ? "LEAVE_APPROVED" : "LEAVE_REJECTED",
                "LeaveRequest", String.valueOf(req.getId()),
                "Leave request " + req.getStatus() + " for " + req.getStaffProfile().getStaffCode(), null));

        return mapLeaveRequest(req);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getLeavesForStaff(Long staffProfileId) {
        return leaveRequestRepository.findByStaffProfileIdOrderByCreatedAtDesc(staffProfileId)
                .stream().map(this::mapLeaveRequest).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllLeaves(String status) {
        List<LeaveRequest> list = (status != null && !status.isBlank())
                ? leaveRequestRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase())
                : leaveRequestRepository.findAllByOrderByCreatedAtDesc();
        return list.stream().map(this::mapLeaveRequest).toList();
    }

    @Transactional
    public Map<String, Object> applyOnDuty(Long staffProfileId, LocalDate dutyDate, LocalDate endDate, String purpose, String locationName, String remarks) {
        LocalDate end = endDate != null ? endDate : dutyDate;
        if (dutyDate == null || end.isBefore(dutyDate)) {
            throw new BadRequestException("Valid dutyDate and endDate are required.");
        }
        StaffProfile staff = staffProfileRepository.findById(staffProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found: " + staffProfileId));

        OnDutyRequest od = new OnDutyRequest();
        od.setStaffProfile(staff);
        od.setDutyDate(dutyDate);
        od.setEndDate(end);
        od.setPurpose(purpose.trim());
        od.setLocationName(locationName);
        od.setRemarks(remarks);
        od.setStatus("PENDING");
        od = onDutyRequestRepository.save(od);

        auditLogRepository.save(new AuditLog(staff.getUser(), "ON_DUTY_APPLIED", "OnDutyRequest",
                String.valueOf(od.getId()), "On-duty submitted for " + dutyDate + " to " + end, null));
        return mapOnDuty(od);
    }

    @Transactional
    public Map<String, Object> decideOnDuty(Long requestId, boolean approve, String remarks, User reviewer) {
        OnDutyRequest od = onDutyRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("On-duty request not found: " + requestId));
        if (!"PENDING".equalsIgnoreCase(od.getStatus())) {
            throw new ConflictException("On-duty request has already been processed (" + od.getStatus() + ").");
        }
        od.setStatus(approve ? "APPROVED" : "REJECTED");
        od.setReviewedBy(reviewer);
        od.setReviewRemarks(remarks);
        od.setReviewedAt(OffsetDateTime.now());
        od = onDutyRequestRepository.save(od);

        auditLogRepository.save(new AuditLog(reviewer, approve ? "ON_DUTY_APPROVED" : "ON_DUTY_REJECTED",
                "OnDutyRequest", String.valueOf(od.getId()),
                "On-duty " + od.getStatus() + " for " + od.getStaffProfile().getStaffCode(), null));
        return mapOnDuty(od);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getOnDutyForStaff(Long staffProfileId) {
        return onDutyRequestRepository.findByStaffProfileIdOrderByCreatedAtDesc(staffProfileId)
                .stream().map(this::mapOnDuty).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllOnDuty(String status) {
        List<OnDutyRequest> list = (status != null && !status.isBlank())
                ? onDutyRequestRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase())
                : onDutyRequestRepository.findAllByOrderByCreatedAtDesc();
        return list.stream().map(this::mapOnDuty).toList();
    }

    @Transactional(readOnly = true)
    public List<Holiday> getHolidays() {
        return holidayRepository.findByActiveTrueOrderByHolidayDateAsc();
    }

    @Transactional
    public Holiday addHoliday(LocalDate date, String name, String type, String description) {
        if (holidayRepository.findByHolidayDate(date).isPresent()) {
            throw new ConflictException("A holiday already exists on " + date);
        }
        Holiday h = new Holiday();
        h.setHolidayDate(date);
        h.setName(name.trim());
        h.setHolidayType(type != null && !type.isBlank() ? type.trim().toUpperCase() : "INSTITUTIONAL");
        h.setDescription(description);
        h.setActive(true);
        return holidayRepository.save(h);
    }

    @Transactional
    public void deleteHoliday(Long id) {
        Holiday h = holidayRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Holiday not found: " + id));
        holidayRepository.delete(h);
    }

    private Map<String, Object> mapBalance(LeaveBalance lb) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", lb.getId());
        m.put("leaveTypeCode", lb.getLeaveType().getCode());
        m.put("leaveTypeName", lb.getLeaveType().getName());
        m.put("paid", lb.getLeaveType().isPaid());
        m.put("allowHalfDay", lb.getLeaveType().isAllowHalfDay());
        m.put("year", lb.getLeaveYear());
        m.put("allocatedDays", lb.getAllocatedDays());
        m.put("usedDays", lb.getUsedDays());
        m.put("remainingDays", lb.getRemainingDays());
        return m;
    }

    private Map<String, Object> mapLeaveRequest(LeaveRequest r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("staffProfileId", r.getStaffProfile().getId());
        m.put("staffCode", r.getStaffProfile().getStaffCode());
        m.put("staffName", r.getStaffProfile().getFullName());
        m.put("department", r.getStaffProfile().getDepartment());
        m.put("leaveTypeCode", r.getLeaveType().getCode());
        m.put("leaveTypeName", r.getLeaveType().getName());
        m.put("paid", r.getLeaveType().isPaid());
        m.put("startDate", r.getStartDate());
        m.put("endDate", r.getEndDate());
        m.put("totalDays", r.getTotalDays());
        m.put("halfDay", r.isHalfDay());
        m.put("halfDaySession", r.getHalfDaySession());
        m.put("reason", r.getReason());
        m.put("status", r.getStatus());
        m.put("reviewedByName", r.getReviewedBy() != null ? r.getReviewedBy().getUsername() : null);
        m.put("reviewRemarks", r.getReviewRemarks());
        m.put("reviewedAt", r.getReviewedAt());
        m.put("createdAt", r.getCreatedAt());
        return m;
    }

    private Map<String, Object> mapOnDuty(OnDutyRequest od) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", od.getId());
        m.put("staffProfileId", od.getStaffProfile().getId());
        m.put("staffCode", od.getStaffProfile().getStaffCode());
        m.put("staffName", od.getStaffProfile().getFullName());
        m.put("department", od.getStaffProfile().getDepartment());
        m.put("dutyDate", od.getDutyDate());
        m.put("endDate", od.getEndDate());
        m.put("purpose", od.getPurpose());
        m.put("locationName", od.getLocationName());
        m.put("remarks", od.getRemarks());
        m.put("status", od.getStatus());
        m.put("reviewedByName", od.getReviewedBy() != null ? od.getReviewedBy().getUsername() : null);
        m.put("reviewRemarks", od.getReviewRemarks());
        m.put("reviewedAt", od.getReviewedAt());
        m.put("createdAt", od.getCreatedAt());
        return m;
    }
}

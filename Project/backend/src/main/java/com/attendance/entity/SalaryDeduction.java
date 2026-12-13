package com.attendance.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(
    name = "salary_deductions",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_salary_staff_month", columnNames = {"staff_profile_id", "payroll_year", "payroll_month"})
    }
)
public class SalaryDeduction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;

    @Column(name = "payroll_year", nullable = false)
    private int payrollYear;

    @Column(name = "payroll_month", nullable = false)
    private int payrollMonth;

    @Column(name = "working_days", nullable = false)
    private int workingDays;

    @Column(name = "present_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal presentDays = BigDecimal.ZERO;

    @Column(name = "paid_leave_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal paidLeaveDays = BigDecimal.ZERO;

    @Column(name = "unpaid_leave_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal unpaidLeaveDays = BigDecimal.ZERO;

    @Column(name = "half_days", nullable = false)
    private int halfDays = 0;

    @Column(name = "late_count", nullable = false)
    private int lateCount = 0;

    @Column(name = "absent_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal absentDays = BigDecimal.ZERO;

    @Column(name = "gross_salary", nullable = false, precision = 12, scale = 2)
    private BigDecimal grossSalary = BigDecimal.ZERO;

    @Column(name = "late_deduction_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal lateDeductionAmount = BigDecimal.ZERO;

    @Column(name = "half_day_deduction_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal halfDayDeductionAmount = BigDecimal.ZERO;

    @Column(name = "absent_deduction_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal absentDeductionAmount = BigDecimal.ZERO;

    @Column(name = "unpaid_leave_deduction_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal unpaidLeaveDeductionAmount = BigDecimal.ZERO;

    @Column(name = "total_deduction", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalDeduction = BigDecimal.ZERO;

    @Column(name = "net_salary", nullable = false, precision = 12, scale = 2)
    private BigDecimal netSalary = BigDecimal.ZERO;

    @Column(name = "policy_snapshot", columnDefinition = "TEXT")
    private String policySnapshot;

    @Column(name = "calculated_by_user_id")
    private Long calculatedByUserId;

    @Column(name = "calculated_at", nullable = false)
    private OffsetDateTime calculatedAt = OffsetDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }
    public int getPayrollYear() { return payrollYear; }
    public void setPayrollYear(int payrollYear) { this.payrollYear = payrollYear; }
    public int getPayrollMonth() { return payrollMonth; }
    public void setPayrollMonth(int payrollMonth) { this.payrollMonth = payrollMonth; }
    public int getWorkingDays() { return workingDays; }
    public void setWorkingDays(int workingDays) { this.workingDays = workingDays; }
    public BigDecimal getPresentDays() { return presentDays; }
    public void setPresentDays(BigDecimal presentDays) { this.presentDays = presentDays; }
    public BigDecimal getPaidLeaveDays() { return paidLeaveDays; }
    public void setPaidLeaveDays(BigDecimal paidLeaveDays) { this.paidLeaveDays = paidLeaveDays; }
    public BigDecimal getUnpaidLeaveDays() { return unpaidLeaveDays; }
    public void setUnpaidLeaveDays(BigDecimal unpaidLeaveDays) { this.unpaidLeaveDays = unpaidLeaveDays; }
    public int getHalfDays() { return halfDays; }
    public void setHalfDays(int halfDays) { this.halfDays = halfDays; }
    public int getLateCount() { return lateCount; }
    public void setLateCount(int lateCount) { this.lateCount = lateCount; }
    public BigDecimal getAbsentDays() { return absentDays; }
    public void setAbsentDays(BigDecimal absentDays) { this.absentDays = absentDays; }
    public BigDecimal getGrossSalary() { return grossSalary; }
    public void setGrossSalary(BigDecimal grossSalary) { this.grossSalary = grossSalary; }
    public BigDecimal getLateDeductionAmount() { return lateDeductionAmount; }
    public void setLateDeductionAmount(BigDecimal lateDeductionAmount) { this.lateDeductionAmount = lateDeductionAmount; }
    public BigDecimal getHalfDayDeductionAmount() { return halfDayDeductionAmount; }
    public void setHalfDayDeductionAmount(BigDecimal halfDayDeductionAmount) { this.halfDayDeductionAmount = halfDayDeductionAmount; }
    public BigDecimal getAbsentDeductionAmount() { return absentDeductionAmount; }
    public void setAbsentDeductionAmount(BigDecimal absentDeductionAmount) { this.absentDeductionAmount = absentDeductionAmount; }
    public BigDecimal getUnpaidLeaveDeductionAmount() { return unpaidLeaveDeductionAmount; }
    public void setUnpaidLeaveDeductionAmount(BigDecimal unpaidLeaveDeductionAmount) { this.unpaidLeaveDeductionAmount = unpaidLeaveDeductionAmount; }
    public BigDecimal getTotalDeduction() { return totalDeduction; }
    public void setTotalDeduction(BigDecimal totalDeduction) { this.totalDeduction = totalDeduction; }
    public BigDecimal getNetSalary() { return netSalary; }
    public void setNetSalary(BigDecimal netSalary) { this.netSalary = netSalary; }
    public String getPolicySnapshot() { return policySnapshot; }
    public void setPolicySnapshot(String policySnapshot) { this.policySnapshot = policySnapshot; }
    public Long getCalculatedByUserId() { return calculatedByUserId; }
    public void setCalculatedByUserId(Long calculatedByUserId) { this.calculatedByUserId = calculatedByUserId; }
    public OffsetDateTime getCalculatedAt() { return calculatedAt; }
    public void setCalculatedAt(OffsetDateTime calculatedAt) { this.calculatedAt = calculatedAt; }
}

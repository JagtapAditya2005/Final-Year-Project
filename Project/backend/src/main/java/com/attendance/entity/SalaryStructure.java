package com.attendance.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "salary_structures")
public class SalaryStructure {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_profile_id", nullable = false, unique = true)
    private StaffProfile staffProfile;

    @Column(name = "monthly_basic_salary", nullable = false, precision = 12, scale = 2)
    private BigDecimal monthlyBasicSalary = new BigDecimal("50000.00");

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal allowances = new BigDecimal("10000.00");

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom = LocalDate.now();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = OffsetDateTime.now(); }

    public BigDecimal getGrossSalary() {
        return monthlyBasicSalary.add(allowances);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public StaffProfile getStaffProfile() { return staffProfile; }
    public void setStaffProfile(StaffProfile staffProfile) { this.staffProfile = staffProfile; }
    public BigDecimal getMonthlyBasicSalary() { return monthlyBasicSalary; }
    public void setMonthlyBasicSalary(BigDecimal monthlyBasicSalary) { this.monthlyBasicSalary = monthlyBasicSalary; }
    public BigDecimal getAllowances() { return allowances; }
    public void setAllowances(BigDecimal allowances) { this.allowances = allowances; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}

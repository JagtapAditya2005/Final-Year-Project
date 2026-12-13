package com.attendance.service;

import com.attendance.entity.AttendancePolicy;
import com.attendance.entity.AuditLog;
import com.attendance.entity.User;
import com.attendance.repository.AttendancePolicyRepository;
import com.attendance.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttendancePolicyService {
    private final AttendancePolicyRepository policyRepository;
    private final AuditLogRepository auditLogRepository;

    public AttendancePolicyService(AttendancePolicyRepository policyRepository, AuditLogRepository auditLogRepository) {
        this.policyRepository = policyRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public AttendancePolicy getActivePolicy() {
        return policyRepository.findFirstByActiveTrueOrderByIdAsc()
                .orElseGet(() -> {
                    AttendancePolicy def = new AttendancePolicy();
                    def.setPolicyName("DEFAULT_CAMPUS_POLICY");
                    return policyRepository.save(def);
                });
    }

    @Transactional
    public AttendancePolicy updatePolicy(AttendancePolicy incoming, User actor) {
        AttendancePolicy policy = getActivePolicy();
        if (incoming.getShiftStartTime() != null) policy.setShiftStartTime(incoming.getShiftStartTime());
        if (incoming.getShiftEndTime() != null) policy.setShiftEndTime(incoming.getShiftEndTime());
        policy.setGraceMinutes(Math.max(0, incoming.getGraceMinutes()));
        policy.setEarlyLeaveGraceMinutes(Math.max(0, incoming.getEarlyLeaveGraceMinutes()));
        policy.setHalfDayThresholdMinutes(Math.max(60, incoming.getHalfDayThresholdMinutes()));
        policy.setFullDayMinMinutes(Math.max(120, incoming.getFullDayMinMinutes()));
        policy.setDefaultGeofenceRadiusMeters(Math.max(10.0, incoming.getDefaultGeofenceRadiusMeters()));
        policy.setMaxGpsAccuracyMeters(Math.max(5.0, Math.min(5000.0, incoming.getMaxGpsAccuracyMeters())));
        if (incoming.getMaxLocationAgeSeconds() > 0) {
            policy.setMaxLocationAgeSeconds(Math.max(5, Math.min(300, incoming.getMaxLocationAgeSeconds())));
        }
        if (incoming.getGpsAcquisitionTimeoutMs() > 0) {
            policy.setGpsAcquisitionTimeoutMs(Math.max(2000, Math.min(60000, incoming.getGpsAcquisitionTimeoutMs())));
        }
        if (incoming.getGpsSampleCount() > 0) {
            policy.setGpsSampleCount(Math.max(1, Math.min(10, incoming.getGpsSampleCount())));
        }
        if (incoming.getMinLocationStabilityMeters() > 0) {
            policy.setMinLocationStabilityMeters(Math.max(5.0, Math.min(200.0, incoming.getMinLocationStabilityMeters())));
        }
        if (incoming.getMaxLocationRetries() > 0) {
            policy.setMaxLocationRetries(Math.max(1, Math.min(10, incoming.getMaxLocationRetries())));
        }
        policy.setLivenessMinScore(Math.max(0.1, Math.min(1.0, incoming.getLivenessMinScore())));
        policy.setFaceMatchThreshold(Math.max(0.4, Math.min(0.95, incoming.getFaceMatchThreshold())));
        policy.setWorkingDaysPerMonth(Math.max(1, Math.min(31, incoming.getWorkingDaysPerMonth())));
        policy.setLateGraceCountPerMonth(Math.max(0, incoming.getLateGraceCountPerMonth()));
        if (incoming.getLateDeductionPerInstance() != null) {
            policy.setLateDeductionPerInstance(incoming.getLateDeductionPerInstance());
        }
        if (incoming.getHalfDayDeductionFactor() != null) {
            policy.setHalfDayDeductionFactor(incoming.getHalfDayDeductionFactor());
        }
        if (incoming.getUnpaidAbsentDeductionFactor() != null) {
            policy.setUnpaidAbsentDeductionFactor(incoming.getUnpaidAbsentDeductionFactor());
        }
        if (actor != null) {
            policy.setUpdatedByUserId(actor.getId());
        }
        AttendancePolicy saved = policyRepository.save(policy);

        auditLogRepository.save(new AuditLog(
                actor,
                "POLICY_UPDATED",
                "AttendancePolicy",
                String.valueOf(saved.getId()),
                "Updated institutional attendance & salary policy",
                null
        ));
        return saved;
    }
}

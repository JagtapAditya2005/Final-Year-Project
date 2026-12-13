package com.attendance.repository;

import com.attendance.entity.AttendanceRecord;
import com.attendance.entity.AttendanceStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public class AttendanceRecordSpecification {

    public static Specification<AttendanceRecord> filter(
            Long sessionId,
            Long staffProfileId,
            String staffSearch,
            String department,
            AttendanceStatus status,
            OffsetDateTime fromTime,
            OffsetDateTime toTime) {

        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (sessionId != null) {
                predicates.add(cb.equal(root.get("session").get("id"), sessionId));
            }
            if (staffProfileId != null) {
                predicates.add(cb.equal(root.get("staffProfile").get("id"), staffProfileId));
            }
            if (staffSearch != null && !staffSearch.trim().isEmpty()) {
                String term = staffSearch.trim();
                String pattern = "%" + term.toLowerCase() + "%";
                try {
                    Long numericId = Long.parseLong(term);
                    predicates.add(cb.or(
                            cb.equal(root.get("staffProfile").get("id"), numericId),
                            cb.like(cb.lower(root.get("staffProfile").get("staffCode")), pattern),
                            cb.like(cb.lower(root.get("staffProfile").get("firstName")), pattern),
                            cb.like(cb.lower(root.get("staffProfile").get("lastName")), pattern)
                    ));
                } catch (NumberFormatException nfe) {
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("staffProfile").get("staffCode")), pattern),
                            cb.like(cb.lower(root.get("staffProfile").get("firstName")), pattern),
                            cb.like(cb.lower(root.get("staffProfile").get("lastName")), pattern)
                    ));
                }
            }
            if (department != null && !department.trim().isEmpty()) {
                predicates.add(cb.equal(root.get("staffProfile").get("department"), department.trim()));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (fromTime != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("markedAt"), fromTime));
            }
            if (toTime != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("markedAt"), toTime));
            }

            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Specification<AttendanceRecord> filter(
            Long sessionId,
            Long staffProfileId,
            String department,
            AttendanceStatus status,
            OffsetDateTime fromTime,
            OffsetDateTime toTime) {
        return filter(sessionId, staffProfileId, null, department, status, fromTime, toTime);
    }
}

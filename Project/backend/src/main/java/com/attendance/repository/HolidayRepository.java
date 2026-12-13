package com.attendance.repository;

import com.attendance.entity.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {
    List<Holiday> findByActiveTrueOrderByHolidayDateAsc();
    List<Holiday> findByActiveTrueAndHolidayDateBetweenOrderByHolidayDateAsc(LocalDate start, LocalDate end);
    Optional<Holiday> findByHolidayDate(LocalDate holidayDate);
}

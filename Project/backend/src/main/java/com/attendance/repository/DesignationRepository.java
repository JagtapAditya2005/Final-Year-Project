package com.attendance.repository;

import com.attendance.entity.Designation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DesignationRepository extends JpaRepository<Designation, Long> {
    Optional<Designation> findByNameIgnoreCase(String name);
    Optional<Designation> findByCodeIgnoreCase(String code);
    boolean existsByNameIgnoreCase(String name);
    List<Designation> findAllByOrderByNameAsc();
    List<Designation> findByActiveTrueOrderByNameAsc();
}

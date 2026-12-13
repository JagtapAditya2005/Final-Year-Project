package com.attendance.repository;

import com.attendance.entity.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<Department, Long> {
    Optional<Department> findByNameIgnoreCase(String name);
    Optional<Department> findByCodeIgnoreCase(String code);
    boolean existsByNameIgnoreCase(String name);
    List<Department> findAllByOrderByNameAsc();
    List<Department> findByActiveTrueOrderByNameAsc();
}

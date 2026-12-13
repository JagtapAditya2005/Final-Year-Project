package com.attendance.service;

import com.attendance.entity.Department;
import com.attendance.entity.Designation;
import com.attendance.exception.ConflictException;
import com.attendance.exception.ResourceNotFoundException;
import com.attendance.repository.DepartmentRepository;
import com.attendance.repository.DesignationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class OrganizationService {
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;

    public OrganizationService(DepartmentRepository departmentRepository, DesignationRepository designationRepository) {
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
    }

    @Transactional(readOnly = true)
    public List<Department> getAllDepartments(boolean activeOnly) {
        return activeOnly ? departmentRepository.findByActiveTrueOrderByNameAsc() : departmentRepository.findAllByOrderByNameAsc();
    }

    @Transactional
    public Department createDepartment(String code, String name, String description) {
        if (departmentRepository.existsByNameIgnoreCase(name.trim())) {
            throw new ConflictException("Department '" + name.trim() + "' already exists.");
        }
        String cleanCode = (code != null && !code.isBlank())
                ? code.trim().toUpperCase()
                : name.trim().toUpperCase().replaceAll("[^A-Z0-9]+", "_");
        if (departmentRepository.findByCodeIgnoreCase(cleanCode).isPresent()) {
            throw new ConflictException("Department code '" + cleanCode + "' already exists.");
        }
        return departmentRepository.save(new Department(cleanCode, name.trim(), description));
    }

    @Transactional
    public Department updateDepartment(Long id, String name, String description, Boolean active) {
        Department d = departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found with id: " + id));
        if (name != null && !name.isBlank()) d.setName(name.trim());
        if (description != null) d.setDescription(description);
        if (active != null) d.setActive(active);
        return departmentRepository.save(d);
    }

    @Transactional(readOnly = true)
    public List<Designation> getAllDesignations(boolean activeOnly) {
        return activeOnly ? designationRepository.findByActiveTrueOrderByNameAsc() : designationRepository.findAllByOrderByNameAsc();
    }

    @Transactional
    public Designation createDesignation(String code, String name, String description) {
        if (designationRepository.existsByNameIgnoreCase(name.trim())) {
            throw new ConflictException("Designation '" + name.trim() + "' already exists.");
        }
        String cleanCode = (code != null && !code.isBlank())
                ? code.trim().toUpperCase()
                : name.trim().toUpperCase().replaceAll("[^A-Z0-9]+", "_");
        if (designationRepository.findByCodeIgnoreCase(cleanCode).isPresent()) {
            throw new ConflictException("Designation code '" + cleanCode + "' already exists.");
        }
        return designationRepository.save(new Designation(cleanCode, name.trim(), description));
    }

    @Transactional
    public Designation updateDesignation(Long id, String name, String description, Boolean active) {
        Designation g = designationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Designation not found with id: " + id));
        if (name != null && !name.isBlank()) g.setName(name.trim());
        if (description != null) g.setDescription(description);
        if (active != null) g.setActive(active);
        return designationRepository.save(g);
    }
}

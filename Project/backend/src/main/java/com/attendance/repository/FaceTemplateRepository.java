package com.attendance.repository;

import com.attendance.entity.FaceTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface FaceTemplateRepository extends JpaRepository<FaceTemplate, Long> {
    List<FaceTemplate> findByStaffProfileIdAndActiveTrueOrderByIdAsc(Long staffProfileId);
    List<FaceTemplate> findByStaffProfileIdAndActiveTrueAndImageFilenameIsNotNullOrderByIdAsc(Long staffProfileId);
    Optional<FaceTemplate> findFirstByStaffProfileIdAndTemplateLabelOrderByIdAsc(Long staffProfileId, String templateLabel);
    long countByStaffProfileIdAndActiveTrueAndImageFilenameIsNotNull(Long staffProfileId);
    boolean existsByStaffProfileIdAndImageFilename(Long staffProfileId, String imageFilename);
    void deleteByStaffProfileId(Long staffProfileId);
}

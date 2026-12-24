package com.mediway.backend.clinical;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicalRecordRevisionRepository extends JpaRepository<MedicalRecordRevision, Long> {
    List<MedicalRecordRevision> findByMedicalRecordIdOrderByRevisionNumberAsc(Long medicalRecordId);
}

package com.mediway.backend.repository;

import com.mediway.backend.entity.MedicalRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    List<MedicalRecord> findByPatientIdOrderByRecordDateDesc(Long patientId);

    List<MedicalRecord> findByDoctorIdOrderByRecordDateDesc(Long doctorId);

    Page<MedicalRecord> findAllByOrderByRecordDateDesc(Pageable pageable);

    Page<MedicalRecord> findByPatientIdOrderByRecordDateDesc(Long patientId, Pageable pageable);

    Page<MedicalRecord> findByDoctorIdOrderByRecordDateDesc(Long doctorId, Pageable pageable);

    List<MedicalRecord> findByPatientIdAndDoctorIdOrderByRecordDateDesc(Long patientId, Long doctorId);

    List<MedicalRecord> findByAppointmentId(Long appointmentId);
}

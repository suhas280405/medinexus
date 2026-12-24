package com.mediway.backend.repository;

import com.mediway.backend.entity.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    List<Appointment> findByPatientIdOrderByAppointmentDateDesc(Long patientId);
    List<Appointment> findByDoctorIdOrderByAppointmentDateDesc(Long doctorId);
    boolean existsByDoctorIdAndPatientIdAndStatusNot(Long doctorId, Long patientId, Appointment.Status status);
    List<Appointment> findByStatus(Appointment.Status status);
}

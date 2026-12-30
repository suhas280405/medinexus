package com.mediway.backend.repository;

import com.mediway.backend.entity.Appointment;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    @Query("SELECT a.doctorId FROM Appointment a WHERE a.id = :id")
    Optional<Long> findDoctorId(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);

    List<Appointment> findByPatientIdOrderByAppointmentDateDesc(Long patientId);
    List<Appointment> findByDoctorIdOrderByAppointmentDateDesc(Long doctorId);
    Page<Appointment> findAllByOrderByAppointmentDateDesc(Pageable pageable);
    Page<Appointment> findByPatientIdOrderByAppointmentDateDesc(Long patientId, Pageable pageable);
    Page<Appointment> findByDoctorIdOrderByAppointmentDateDesc(Long doctorId, Pageable pageable);
    boolean existsByDoctorIdAndPatientIdAndStatusNot(Long doctorId, Long patientId, Appointment.Status status);
    List<Appointment> findByStatus(Appointment.Status status);
    long countByStatus(Appointment.Status status);

    @Query("SELECT COALESCE(d.specialization, 'Unknown'), COUNT(a) FROM Appointment a LEFT JOIN Doctor d ON a.doctorId = d.id GROUP BY d.specialization")
    List<Object[]> countAppointmentsBySpecialization();

    @Query("SELECT cast(a.appointmentDate as LocalDate), COUNT(a) FROM Appointment a WHERE a.appointmentDate >= :since GROUP BY cast(a.appointmentDate as LocalDate)")
    List<Object[]> countDailyAppointmentsSince(@Param("since") LocalDateTime since);
}

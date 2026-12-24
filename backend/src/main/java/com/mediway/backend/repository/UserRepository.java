package com.mediway.backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.User;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findById(Long id);

    @Query("SELECT DISTINCT u FROM User u JOIN Appointment a ON a.patientId = u.id WHERE a.doctorId = :doctorId AND a.status <> :excludedStatus ORDER BY u.id ASC")
    List<User> findPatientsTreatedByDoctor(@Param("doctorId") Long doctorId, @Param("excludedStatus") Appointment.Status excludedStatus);

    @Query("SELECT DISTINCT u FROM User u JOIN Appointment a ON a.patientId = u.id WHERE a.doctorId = :doctorId AND a.status <> :excludedStatus")
    Page<User> findPatientsTreatedByDoctor(@Param("doctorId") Long doctorId, @Param("excludedStatus") Appointment.Status excludedStatus, Pageable pageable);
}

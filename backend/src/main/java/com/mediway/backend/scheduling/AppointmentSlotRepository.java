package com.mediway.backend.scheduling;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentSlotRepository extends JpaRepository<AppointmentSlot, Long> {
    Optional<AppointmentSlot> findByDoctorIdAndSlotStart(Long doctorId, LocalDateTime slotStart);

    @Query("SELECT s FROM AppointmentSlot s WHERE s.doctorId = :doctorId "
            + "AND s.slotStart < :end AND s.slotEnd > :start "
            + "AND s.status <> com.mediway.backend.scheduling.AppointmentSlot.Status.AVAILABLE")
    List<AppointmentSlot> occupiedDuring(@Param("doctorId") Long doctorId,
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AppointmentSlot s SET s.status = com.mediway.backend.scheduling.AppointmentSlot.Status.RESERVED, "
            + "s.version = s.version + 1, s.updatedAt = :now "
            + "WHERE s.id = :slotId AND s.status = com.mediway.backend.scheduling.AppointmentSlot.Status.AVAILABLE")
    int reserveAvailableSlot(@Param("slotId") Long slotId, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AppointmentSlot s SET s.status = com.mediway.backend.scheduling.AppointmentSlot.Status.AVAILABLE, "
            + "s.version = s.version + 1, s.updatedAt = :now "
            + "WHERE s.id = :slotId AND s.status = com.mediway.backend.scheduling.AppointmentSlot.Status.RESERVED")
    int releaseReservedSlot(@Param("slotId") Long slotId, @Param("now") LocalDateTime now);
}

package com.mediway.backend.notifications;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutboxEvent, Long> {
    @Query(value = """
            SELECT * FROM notification_outbox
            WHERE status IN ('PENDING', 'ACCEPTED', 'PROCESSING') AND next_attempt_at <= :now
            ORDER BY next_attempt_at, id LIMIT 20 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<NotificationOutboxEvent> claimable(@Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM NotificationOutboxEvent e WHERE e.id = :id")
    Optional<NotificationOutboxEvent> findForUpdate(@Param("id") Long id);

    List<NotificationOutboxEvent> findByAppointmentIdOrderByCreatedAtDesc(Long appointmentId);

    Page<NotificationOutboxEvent> findAllByOrderByIdDesc(Pageable pageable);

    long countByStatus(NotificationOutboxEvent.Status status);
}

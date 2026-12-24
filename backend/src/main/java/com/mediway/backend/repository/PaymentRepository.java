package com.mediway.backend.repository;

import com.mediway.backend.entity.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.paypalPaymentId = :paypalPaymentId")
    Optional<Payment> findByPaypalPaymentIdForUpdate(@Param("paypalPaymentId") String paypalPaymentId);

    Optional<Payment> findFirstByUserIdAndAppointmentIdAndStatusAndProviderModeOrderByIdDesc(
            Long userId, Long appointmentId, Payment.Status status, Payment.ProviderMode providerMode);

    List<Payment> findByReconciliationStatus(Payment.ReconciliationStatus reconciliationStatus);

    boolean existsByAppointmentIdAndStatus(Long appointmentId, Payment.Status status);

    List<Payment> findByUserId(Long userId);
    List<Payment> findByUserIdOrderByPaymentDateDesc(Long userId);
    List<Payment> findByAppointmentIdOrderByPaymentDateDesc(Long appointmentId);
    List<Payment> findByAppointmentIdInAndStatus(Collection<Long> appointmentIds, Payment.Status status);
    Optional<Payment> findByPaypalPaymentId(String paypalPaymentId);
    boolean existsByUserIdAndAppointmentIdAndStatus(Long userId, Long appointmentId, Payment.Status status);
    List<Payment> findByStatus(Payment.Status status);
    long countByStatus(Payment.Status status);

    @Query("SELECT FUNCTION('DATE_FORMAT', p.paymentDate, '%Y-%m'), COALESCE(SUM(p.amount), 0) " +
           "FROM Payment p WHERE p.status = com.mediway.backend.entity.Payment$Status.COMPLETED AND p.paymentDate IS NOT NULL " +
           "GROUP BY FUNCTION('DATE_FORMAT', p.paymentDate, '%Y-%m') " +
           "ORDER BY FUNCTION('DATE_FORMAT', p.paymentDate, '%Y-%m') ASC")
    List<Object[]> sumCompletedRevenueByMonth();

    @Query("SELECT p.userId, COALESCE(SUM(p.amount), 0) " +
           "FROM Payment p WHERE p.status = com.mediway.backend.entity.Payment$Status.COMPLETED " +
           "GROUP BY p.userId ORDER BY COALESCE(SUM(p.amount), 0) DESC")
    List<Object[]> sumCompletedRevenueByPatient();

    @Query("SELECT a.doctorId, COALESCE(SUM(p.amount), 0) " +
           "FROM Payment p JOIN Appointment a ON p.appointmentId = a.id " +
           "WHERE p.status = com.mediway.backend.entity.Payment$Status.COMPLETED " +
           "GROUP BY a.doctorId")
    List<Object[]> sumCompletedRevenueByDoctor();

    @Query("SELECT FUNCTION('DATE', p.paymentDate), COUNT(p) " +
           "FROM Payment p WHERE p.status = com.mediway.backend.entity.Payment$Status.PENDING AND p.paymentDate >= :since " +
           "GROUP BY FUNCTION('DATE', p.paymentDate)")
    List<Object[]> countPendingPaymentsSince(@Param("since") LocalDateTime since);
}

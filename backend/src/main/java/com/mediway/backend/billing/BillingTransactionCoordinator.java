package com.mediway.backend.billing;

import com.mediway.backend.audit.AuditService;
import com.mediway.backend.billing.BillingDtos.ReceiptResponse;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.scheduling.SchedulingConflictException;
import com.mediway.backend.security.AccessPolicy;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;

/**
 * Separates short local database state transitions from remote PayPal sandbox HTTP calls so a remote
 * capture and local completion/receipt persistence are cleanly checkpointed and reconcilable.
 */
@Service
public class BillingTransactionCoordinator {
    public record PreparedPendingPayment(Payment payment, boolean alreadyInitialized) { }

    public record PreparedExecution(
            Payment payment,
            boolean alreadyCompleted,
            boolean providerAlreadyCaptured) { }

    public record FinalizedPayment(Payment payment, ReceiptResponse receipt) { }

    private final PaymentRepository payments;
    private final AppointmentRepository appointments;
    private final ReceiptService receipts;
    private final AuditService audit;
    private final AccessPolicy access;

    public BillingTransactionCoordinator(
            PaymentRepository payments,
            AppointmentRepository appointments,
            ReceiptService receipts,
            AuditService audit,
            AccessPolicy access) {
        this.payments = payments;
        this.appointments = appointments;
        this.receipts = receipts;
        this.audit = audit;
        this.access = access;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PreparedPendingPayment preparePendingPayment(
            AccountPrincipal caller,
            Long appointmentId,
            BigDecimal consultationFee,
            String currency,
            Payment.ProviderMode mode) {
        Appointment appointment = lockAppointment(caller, appointmentId);
        access.require(appointment.getPatientId().equals(caller.profileId()));

        if (appointment.getStatus() == Appointment.Status.CANCELLED) {
            throw new SchedulingConflictException(
                    "Cannot create payment for a cancelled appointment",
                    "CANCELLED_APPOINTMENT");
        }
        if (payments.existsByUserIdAndAppointmentIdAndStatus(
                caller.profileId(), appointmentId, Payment.Status.COMPLETED)) {
            throw new IllegalArgumentException("Payment already completed for this appointment");
        }

        Optional<Payment> reusable = payments.findFirstByUserIdAndAppointmentIdAndStatusAndProviderModeOrderByIdDesc(
                caller.profileId(), appointmentId, Payment.Status.PENDING, mode);
        if (reusable.isPresent() && reusable.get().getReconciliationStatus() != Payment.ReconciliationStatus.NONE) {
            throw new SchedulingConflictException("A payment is already being processed", "PAYMENT_IN_PROGRESS");
        }
        if (reusable.isPresent()
                && reusable.get().getPaypalPaymentId() != null
                && !reusable.get().getPaypalPaymentId().isBlank()
                && consultationFee.compareTo(reusable.get().getAmount()) == 0
                && currency.equalsIgnoreCase(reusable.get().getCurrency())) {
            return new PreparedPendingPayment(reusable.get(), true);
        }

        LocalDateTime now = LocalDateTime.now();
        Payment payment = new Payment();
        payment.setAppointmentId(appointmentId);
        payment.setUserId(caller.profileId());
        payment.setAmount(consultationFee);
        payment.setCurrency(currency);
        payment.setProviderMode(mode);
        payment.setProviderConfirmed(false);
        payment.setReconciliationStatus(Payment.ReconciliationStatus.NONE);
        payment.setStatus(Payment.Status.PENDING);
        payment.setPaymentMethod("PAYPAL");
        payment.setPaymentDate(now);
        payment.setUpdatedAt(now);
        Payment saved = payments.save(payment);

        audit.record(caller, "PAYMENT_CREATED", "PAYMENT", saved.getId(), "SUCCESS",
                "appointmentId=" + appointmentId + ",amount=" + consultationFee + ",currency=" + currency + ",mode=" + mode);
        return new PreparedPendingPayment(saved, false);
    }

    @Transactional
    public void attachProviderReference(Long paymentId, String providerPaymentId) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        payment.setPaypalPaymentId(providerPaymentId);
        payment.setUpdatedAt(LocalDateTime.now());
        payments.save(payment);
    }

    @Transactional
    public PreparedExecution prepareExecution(AccountPrincipal caller, String rawIdentifier, boolean isToken) {
        Payment loaded = resolveLockedPayment(rawIdentifier, isToken);
        access.require(loaded.getUserId().equals(caller.profileId()));
        Appointment appointment = lockAppointment(caller, loaded.getAppointmentId());

        if (loaded.getStatus() == Payment.Status.COMPLETED) {
            ReceiptResponse receipt = receipts.ensureReceiptForCompletedPayment(caller, loaded);
            if (loaded.getReconciliationStatus() != Payment.ReconciliationStatus.RECONCILED) {
                loaded.setReconciliationStatus(Payment.ReconciliationStatus.RECONCILED);
                payments.save(loaded);
            }
            return new PreparedExecution(loaded, true, true);
        }

        if (loaded.getReconciliationStatus() == Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING) {
            return new PreparedExecution(loaded, false, true);
        }

        if (loaded.getStatus() == Payment.Status.FAILED) {
            throw new SchedulingConflictException(
                    "Payment has already failed or been cancelled",
                    "PAYMENT_ALREADY_FAILED");
        }

        if (loaded.getReconciliationStatus() == Payment.ReconciliationStatus.EXECUTING) {
            throw new SchedulingConflictException("Payment execution is in progress", "PAYMENT_IN_PROGRESS");
        }
        if (appointment.getStatus() == Appointment.Status.CANCELLED) {
            throw new SchedulingConflictException("Cannot pay for a cancelled appointment", "APPOINTMENT_CANCELLED");
        }
        loaded.setReconciliationStatus(Payment.ReconciliationStatus.EXECUTING);
        payments.save(loaded);
        return new PreparedExecution(loaded, false, false);
    }

    @Transactional
    public void recordProviderCaptured(
            AccountPrincipal caller, Long paymentId, String transactionId, boolean providerConfirmed) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (payment.getStatus() == Payment.Status.COMPLETED) {
            return;
        }
        payment.setTransactionId(transactionId);
        payment.setProviderConfirmed(providerConfirmed);
        payment.setReconciliationStatus(Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING);
        payment.setFailureReason(null);
        payment.setUpdatedAt(LocalDateTime.now());
        payments.save(payment);
        audit.record(caller, "PAYMENT_PROVIDER_CONFIRMED", "PAYMENT", paymentId, "SUCCESS",
                "mode=" + payment.getProviderMode() + ",confirmed=" + providerConfirmed);
    }

    @Transactional
    public void markProviderFailed(AccountPrincipal caller, Long paymentId, String reason) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (payment.getStatus() == Payment.Status.COMPLETED) {
            return;
        }
        payment.setStatus(Payment.Status.FAILED);
        payment.setReconciliationStatus(Payment.ReconciliationStatus.PROVIDER_FAILED);
        payment.setFailureReason(reason != null && reason.length() > 500 ? reason.substring(0, 500) : reason);
        payment.setUpdatedAt(LocalDateTime.now());
        payments.save(payment);
        audit.record(caller, "PAYMENT_PROVIDER_FAILED", "PAYMENT", paymentId, "FAILURE",
                "mode=" + payment.getProviderMode());
    }

    @Transactional
    public FinalizedPayment finalizeLocalCompletionAndReceipt(AccountPrincipal actor, Long paymentId) {
        return finalizeLocalCompletionAndReceipt(actor, paymentId, "PAYMENT_EXECUTED");
    }

    @Transactional
    public FinalizedPayment finalizeLocalCompletionAndReceipt(
            AccountPrincipal actor, Long paymentId, String auditAction) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (!access.admin(actor)) {
            verifyOwnership(actor, payment);
        }

        boolean wasAlreadyCompleted = payment.getStatus() == Payment.Status.COMPLETED;
        boolean providerCapturedPending = payment.getReconciliationStatus()
                == Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING;

        if (!wasAlreadyCompleted && !providerCapturedPending) {
            throw new SchedulingConflictException(
                    "Payment cannot be reconciled before provider capture",
                    "PAYMENT_NOT_CAPTURED");
        }

        if (!wasAlreadyCompleted) {
            payment.setStatus(Payment.Status.COMPLETED);
            payment.setCompletedAppointmentId(payment.getAppointmentId());
        }
        payment.setReconciliationStatus(Payment.ReconciliationStatus.RECONCILED);
        payment.setUpdatedAt(LocalDateTime.now());
        Payment saved = payments.save(payment);

        ReceiptResponse receipt = receipts.ensureReceiptForCompletedPayment(actor, saved);
        audit.record(actor, auditAction,
                "PAYMENT", saved.getId(), "SUCCESS",
                "appointmentId=" + saved.getAppointmentId() + ",mode=" + saved.getProviderMode()
                        + ",confirmed=" + Boolean.TRUE.equals(saved.getProviderConfirmed()));
        return new FinalizedPayment(saved, receipt);
    }

    @Transactional
    public Payment cancelPendingPayment(AccountPrincipal caller, Long paymentId) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        verifyOwnership(caller, payment);

        if (payment.getStatus() == Payment.Status.COMPLETED) {
            throw new SchedulingConflictException(
                    "Completed payments cannot be cancelled",
                    "PAYMENT_ALREADY_COMPLETED");
        }
        if (payment.getReconciliationStatus() == Payment.ReconciliationStatus.EXECUTING) {
            throw new SchedulingConflictException("Payment execution is in progress", "PAYMENT_IN_PROGRESS");
        }
        if (payment.getReconciliationStatus() == Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING) {
            throw new SchedulingConflictException(
                    "Provider already captured payment; run reconciliation instead of cancelling",
                    "PAYMENT_PENDING_RECONCILIATION");
        }

        payment.setStatus(Payment.Status.FAILED);
        payment.setFailureReason("Cancelled by user");
        payment.setUpdatedAt(LocalDateTime.now());
        Payment saved = payments.save(payment);
        audit.record(caller, "PAYMENT_CANCELLED", "PAYMENT", saved.getId(), "SUCCESS",
                "appointmentId=" + saved.getAppointmentId());
        return saved;
    }

    private Payment resolveLockedPayment(String rawIdentifier, boolean isToken) {
        if (isToken) {
            String extractedId = rawIdentifier.startsWith("EC-")
                    ? rawIdentifier.substring(3)
                    : rawIdentifier;
            return payments.findByPaypalPaymentIdForUpdate(extractedId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        }
        try {
            Long id = Long.valueOf(rawIdentifier);
            return payments.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        } catch (NumberFormatException ignored) {
            return payments.findByPaypalPaymentIdForUpdate(rawIdentifier)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        }
    }

    private Appointment lockAppointment(AccountPrincipal caller, Long appointmentId) {
        Appointment appointment = appointments.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.requireAppointment(caller, appointment);
        return appointment;
    }

    private void verifyOwnership(AccountPrincipal caller, Payment payment) {
        access.require(payment.getUserId().equals(caller.profileId()));
        access.appointment(caller, payment.getAppointmentId());
    }
}

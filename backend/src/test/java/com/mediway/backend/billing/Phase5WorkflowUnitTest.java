package com.mediway.backend.billing;

import com.mediway.backend.audit.AuditEvent;
import com.mediway.backend.audit.AuditEventRepository;
import com.mediway.backend.audit.AuditService;
import com.mediway.backend.billing.BillingDtos.CreatePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecutePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ReceiptResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.ClinicalRecordRequest;
import com.mediway.backend.clinical.MedicalRecordRevision;
import com.mediway.backend.clinical.MedicalRecordRevisionRepository;
import com.mediway.backend.clinical.MedicalRecordService;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.MedicalRecord;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.ReceiptRepository;
import com.mediway.backend.security.AccessPolicy;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class Phase5WorkflowUnitTest {

    @Test
    void deployedProfileDisablesSimulatedPaymentsAndProviderFailuresNeverBecomeSuccess() {
        PaymentRepository payments = mock(PaymentRepository.class);
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        ReceiptRepository receiptRepo = mock(ReceiptRepository.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        AccessPolicy access = new AccessPolicy(appointments);
        AuditService audit = mock(AuditService.class);
        ReceiptService receipts = mock(ReceiptService.class);

        BillingTransactionCoordinator coordinator = new BillingTransactionCoordinator(
                payments, appointments, receipts, audit, access);

        MockEnvironment prodEnv = new MockEnvironment().withProperty("dummy", "1");
        prodEnv.setActiveProfiles("prod");

        BillingService service = new BillingService(
                payments, receiptRepo, gateway, coordinator, prodEnv, access);
        // Even if someone forgets and leaves useSimulatedCheckout=true in config, prod disables simulation
        ReflectionTestUtils.setField(service, "useSimulatedCheckout", true);
        assertFalse(service.isSimulatedModeAllowed());

        Appointment appt = new Appointment(10L, 20L, LocalDateTime.now().plusDays(1), "Consult");
        appt.setId(7L);
        when(appointments.findById(7L)).thenReturn(Optional.of(appt));
        Payment pending = new Payment(10L, 7L, new BigDecimal("500.00"), "PAYPAL");
        pending.setId(55L);
        pending.setCurrency("USD");
        pending.setProviderMode(Payment.ProviderMode.PAYPAL_SANDBOX);
        when(payments.save(any(Payment.class))).thenReturn(pending);
        when(payments.findByIdForUpdate(55L)).thenReturn(Optional.of(pending));

        when(gateway.createSandboxPayment(eq(7L), eq(new BigDecimal("500.00")), eq("USD"), any()))
                .thenThrow(new BillingIntegrationException("PayPal timeout", "PROVIDER_UNAVAILABLE"));

        AccountPrincipal owner = new AccountPrincipal(1L, "owner@example.org", "hash", Account.Role.PATIENT, 10L);
        assertThrows(BillingIntegrationException.class,
                () -> service.createPayment(owner, new CreatePaymentRequest(7L)));

        assertEquals(Payment.Status.FAILED, pending.getStatus());
        assertEquals(Payment.ReconciliationStatus.PROVIDER_FAILED, pending.getReconciliationStatus());
        assertFalse(Boolean.TRUE.equals(pending.getProviderConfirmed()));
    }

    @Test
    void providerSuccessFollowedByLocalFailureReconcilesWithoutRechargingProvider() {
        PaymentRepository payments = mock(PaymentRepository.class);
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        ReceiptRepository receiptRepo = mock(ReceiptRepository.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        AccessPolicy access = new AccessPolicy(appointments);
        AuditService audit = mock(AuditService.class);
        ReceiptService receipts = mock(ReceiptService.class);

        BillingTransactionCoordinator realCoordinator = new BillingTransactionCoordinator(
                payments, appointments, receipts, audit, access);
        BillingTransactionCoordinator coordinatorSpy = spy(realCoordinator);

        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        BillingService service = new BillingService(
                payments, receiptRepo, gateway, coordinatorSpy, devEnv, access);
        ReflectionTestUtils.setField(service, "useSimulatedCheckout", false);

        Appointment appt = new Appointment(10L, 20L, LocalDateTime.now().plusDays(1), "Consult");
        appt.setId(7L);
        when(appointments.findById(7L)).thenReturn(Optional.of(appt));

        Payment payment = new Payment(10L, 7L, new BigDecimal("500.00"), "PAYPAL");
        payment.setId(88L);
        payment.setCurrency("USD");
        payment.setProviderMode(Payment.ProviderMode.PAYPAL_SANDBOX);
        payment.setPaypalPaymentId("PAYID-SANDBOX-88");

        when(payments.findById(88L)).thenReturn(Optional.of(payment));
        when(payments.findByIdForUpdate(88L)).thenReturn(Optional.of(payment));
        when(payments.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(gateway.executeAndVerify("PAYID-SANDBOX-88", "PAYER-1", new BigDecimal("500.00"), "USD"))
                .thenReturn(new PaymentGateway.ExecutedCheckout("SALE-123", "USD", new BigDecimal("500.00")));

        // First attempt: provider captures cleanly, then local receipt/DB finalizer throws transient failure
        doThrow(new IllegalStateException("Simulated DB write failure after capture"))
                .doCallRealMethod()
                .when(coordinatorSpy)
                .finalizeLocalCompletionAndReceipt(any(), eq(88L));

        AccountPrincipal owner = new AccountPrincipal(1L, "owner@example.org", "hash", Account.Role.PATIENT, 10L);
        assertThrows(IllegalStateException.class,
                () -> service.executePayment(owner, new ExecutePaymentRequest("88", "PAYER-1")));

        assertEquals(Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING, payment.getReconciliationStatus());
        assertEquals(Payment.Status.PENDING, payment.getStatus());
        assertEquals("SALE-123", payment.getTransactionId());
        assertTrue(Boolean.TRUE.equals(payment.getProviderConfirmed()));

        ReceiptResponse generatedReceipt = new ReceiptResponse(
                10L, "RCP-20261225-00001", 88L, 10L, 7L,
                new BigDecimal("500.00"), "USD", Payment.ProviderMode.PAYPAL_SANDBOX,
                false, true, "PAYPAL", "SALE-123", "Jane", "jane@example.org",
                "Dr. House", "Medical Consultation", LocalDateTime.now(), "MEDIWAY-RECEIPT:1");
        when(receipts.ensureReceiptForCompletedPayment(owner, payment)).thenReturn(generatedReceipt);

        // Retry / Reconcile succeeds and NEVER invokes remote PayPal execute a second time
        var reconciled = service.reconcilePayment(owner, 88L);
        assertTrue(reconciled.success());
        assertEquals(Payment.Status.COMPLETED, reconciled.status());
        assertEquals(Payment.ReconciliationStatus.RECONCILED, reconciled.reconciliationStatus());
        assertEquals("RCP-20261225-00001", reconciled.receiptNumber());
        verify(gateway, times(1)).executeAndVerify(any(), any(), any(), any());
    }

    @Test
    void auditMetadataExcludesSensitiveClinicalContent() {
        MedicalRecordRepository records = mock(MedicalRecordRepository.class);
        MedicalRecordRevisionRepository revisions = mock(MedicalRecordRevisionRepository.class);
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        AuditEventRepository auditRepo = mock(AuditEventRepository.class);
        when(auditRepo.save(any(AuditEvent.class))).thenAnswer(i -> i.getArgument(0));
        AuditService audit = new AuditService(auditRepo);
        MedicalRecordService service = new MedicalRecordService(
                records, revisions, audit, new AccessPolicy(appointments));

        AccountPrincipal doctor = new AccountPrincipal(3L, "d@example.org", "h", Account.Role.DOCTOR, 20L);
        when(appointments.existsByDoctorIdAndPatientIdAndStatusNot(20L, 10L, Appointment.Status.CANCELLED))
                .thenReturn(true);
        when(records.save(any(MedicalRecord.class))).thenAnswer(i -> {
            MedicalRecord r = i.getArgument(0);
            r.setId(42L);
            return r;
        });

        service.create(doctor, new ClinicalRecordRequest(
                10L, null, "SECRET-DIAGNOSIS-XYZ", "SECRET-TREATMENT", "SECRET-RX-50MG", "SECRET-NOTE"));

        verify(revisions).save(argThat(rev ->
                rev.getRevisionNumber() == 1
                        && rev.getAction() == MedicalRecordRevision.Action.CREATED
                        && "SECRET-DIAGNOSIS-XYZ".equals(rev.getDiagnosis())));
        verify(auditRepo).save(argThat(event ->
                event.getMetadataSummary() != null
                        && !event.getMetadataSummary().contains("SECRET-DIAGNOSIS-XYZ")
                        && !event.getMetadataSummary().contains("SECRET-RX-50MG")
                        && !event.getMetadataSummary().contains("SECRET-NOTE")));
    }
}

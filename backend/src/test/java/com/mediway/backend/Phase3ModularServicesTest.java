package com.mediway.backend;

import com.mediway.backend.audit.AuditService;
import com.mediway.backend.billing.BillingDtos.CreatePaymentRequest;
import com.mediway.backend.billing.BillingService;
import com.mediway.backend.billing.BillingTransactionCoordinator;
import com.mediway.backend.billing.PaymentGateway;
import com.mediway.backend.billing.ReceiptService;
import com.mediway.backend.clinical.MedicalRecordDtos.ClinicalRecordRequest;
import com.mediway.backend.clinical.MedicalRecordRevisionRepository;
import com.mediway.backend.clinical.MedicalRecordService;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.MedicalRecord;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.entity.User;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.reporting.ReportingService;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.ReceiptRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.scheduling.AppointmentDtos.BookAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateAppointmentStatusRequest;
import com.mediway.backend.scheduling.AppointmentService;
import com.mediway.backend.scheduling.AppointmentSlotRepository;
import com.mediway.backend.scheduling.BookingIdempotencyRepository;
import com.mediway.backend.scheduling.DoctorAvailabilityRepository;
import com.mediway.backend.scheduling.DoctorAvailabilityService;
import com.mediway.backend.security.AccessPolicy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class Phase3ModularServicesTest {

    @Test
    void appointmentServiceBatchLoadsWithoutPerRowQueriesAndRejectsDisabledDoctor() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        DoctorRepository doctors = mock(DoctorRepository.class);
        UserRepository patients = mock(UserRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        AccountRepository accounts = mock(AccountRepository.class);
        AccessPolicy access = new AccessPolicy(appointments);
        DoctorAvailabilityRepository availabilities = mock(DoctorAvailabilityRepository.class);
        AppointmentSlotRepository slots = mock(AppointmentSlotRepository.class);
        BookingIdempotencyRepository idempotencyKeys = mock(BookingIdempotencyRepository.class);
        DoctorAvailabilityService availabilityService = new DoctorAvailabilityService(
                doctors, accounts, availabilities, slots, access, Clock.systemUTC());

        AppointmentService service = new AppointmentService(
                appointments, doctors, patients, payments, accounts, access,
                availabilityService, slots, idempotencyKeys);

        Appointment a1 = new Appointment(10L, 20L, LocalDateTime.now().plusDays(1), "Checkup 1");
        a1.setId(1L);
        Appointment a2 = new Appointment(10L, 20L, LocalDateTime.now().plusDays(2), "Checkup 2");
        a2.setId(2L);

        Doctor doc = new Doctor();
        doc.setId(20L);
        doc.setName("Dr. House");
        doc.setSpecialization("Diagnostics");

        User patient = new User();
        patient.setId(10L);
        patient.setName("Jane");
        patient.setEmail("jane@example.org");

        Payment paid = new Payment(10L, 1L, new BigDecimal("500.00"), "PAYPAL");
        paid.setStatus(Payment.Status.COMPLETED);

        when(appointments.findByPatientIdOrderByAppointmentDateDesc(10L)).thenReturn(List.of(a1, a2));
        when(doctors.findAllById(any())).thenReturn(List.of(doc));
        when(patients.findAllById(any())).thenReturn(List.of(patient));
        when(payments.findByAppointmentIdInAndStatus(List.of(1L, 2L), Payment.Status.COMPLETED))
                .thenReturn(List.of(paid));

        AccountPrincipal caller = new AccountPrincipal(1L, "jane@example.org", "hash", Account.Role.PATIENT, 10L);
        var responses = service.listForCaller(caller);

        assertEquals(2, responses.size());
        assertTrue(responses.get(0).isPaid());
        assertFalse(responses.get(1).isPaid());
        verify(doctors, times(1)).findAllById(any());
        verify(doctors, never()).findById(any());

        when(doctors.findByIdForUpdate(20L)).thenReturn(Optional.of(doc));
        when(accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, 20L)).thenReturn(false);
        assertThrows(IllegalArgumentException.class, () -> service.book(
                caller, new BookAppointmentRequest(20L, "2099-01-01", "10:00", "Visit")));
    }

    @Test
    void appointmentServiceStoresReasonOnAdminCancellation() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        DoctorRepository doctors = mock(DoctorRepository.class);
        UserRepository patients = mock(UserRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        AccountRepository accounts = mock(AccountRepository.class);
        AccessPolicy access = new AccessPolicy(appointments);
        DoctorAvailabilityRepository availabilities = mock(DoctorAvailabilityRepository.class);
        AppointmentSlotRepository slots = mock(AppointmentSlotRepository.class);
        BookingIdempotencyRepository idempotencyKeys = mock(BookingIdempotencyRepository.class);
        DoctorAvailabilityService availabilityService = new DoctorAvailabilityService(
                doctors, accounts, availabilities, slots, access, Clock.systemUTC());

        AppointmentService service = new AppointmentService(
                appointments,
                doctors,
                patients,
                payments,
                accounts,
                access,
                availabilityService,
                slots,
                idempotencyKeys);

        Appointment appt = new Appointment(10L, 20L, LocalDateTime.now().plusDays(1), "Initial");
        appt.setId(5L);
        when(appointments.findById(5L)).thenReturn(Optional.of(appt));
        when(appointments.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        AccountPrincipal admin = new AccountPrincipal(99L, "admin@example.org", "hash", Account.Role.ADMIN, null);
        var updated = service.updateStatus(admin, 5L,
                new UpdateAppointmentStatusRequest(Appointment.Status.CANCELLED, "Doctor unavailable"));

        assertEquals(Appointment.Status.CANCELLED, updated.status());
        assertEquals("Doctor unavailable", updated.notes());
    }

    @Test
    void billingServiceEnforcesOwnershipAndServerSideConsultationFee() {
        PaymentRepository payments = mock(PaymentRepository.class);
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        ReceiptRepository receiptRepo = mock(ReceiptRepository.class);
        AccessPolicy access = new AccessPolicy(appointments);
        AuditService audit = mock(AuditService.class);
        ReceiptService receipts = mock(ReceiptService.class);
        BillingTransactionCoordinator coordinator = new BillingTransactionCoordinator(
                payments, appointments, receipts, audit, access);
        BillingService service = new BillingService(
                payments, receiptRepo, mock(PaymentGateway.class), coordinator, null, access);

        Appointment appt = new Appointment(10L, 20L, LocalDateTime.now().plusDays(1), "Consult");
        appt.setId(7L);
        when(appointments.findById(7L)).thenReturn(Optional.of(appt));
        when(payments.save(any(Payment.class))).thenAnswer(i -> {
            Payment p = i.getArgument(0);
            if (p.getId() == null) {
                p.setId(55L);
            }
            return p;
        });
        when(payments.findByIdForUpdate(55L)).thenAnswer(i -> {
            Payment p = new Payment(10L, 7L, new BigDecimal("500.00"), "PAYPAL");
            p.setId(55L);
            return Optional.of(p);
        });

        AccountPrincipal otherPatient = new AccountPrincipal(2L, "other@example.org", "hash", Account.Role.PATIENT, 11L);
        assertThrows(AccessDeniedException.class,
                () -> service.createPayment(otherPatient, new CreatePaymentRequest(7L)));

        AccountPrincipal owner = new AccountPrincipal(1L, "owner@example.org", "hash", Account.Role.PATIENT, 10L);
        var action = service.createPayment(owner, new CreatePaymentRequest(7L));
        assertTrue(action.success());
        assertEquals(55L, action.paymentId());
        verify(payments, atLeastOnce()).save(argThat(p ->
                new BigDecimal("500.00").compareTo(p.getAmount()) == 0
                        && "USD".equals(p.getCurrency())));
    }

    @Test
    void medicalRecordServiceDerivesAuthorFromPrincipalAndEnforcesAuthorEdit() {
        MedicalRecordRepository records = mock(MedicalRecordRepository.class);
        MedicalRecordRevisionRepository revisions = mock(MedicalRecordRevisionRepository.class);
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        AccessPolicy access = new AccessPolicy(appointments);
        MedicalRecordService service = new MedicalRecordService(
                records, revisions, mock(AuditService.class), access);

        AccountPrincipal doc1 = new AccountPrincipal(3L, "d1@example.org", "hash", Account.Role.DOCTOR, 20L);
        AccountPrincipal doc2 = new AccountPrincipal(4L, "d2@example.org", "hash", Account.Role.DOCTOR, 21L);

        when(appointments.existsByDoctorIdAndPatientIdAndStatusNot(20L, 10L, Appointment.Status.CANCELLED))
                .thenReturn(true);
        when(appointments.existsByDoctorIdAndPatientIdAndStatusNot(21L, 10L, Appointment.Status.CANCELLED))
                .thenReturn(true);
        when(records.save(any(MedicalRecord.class))).thenAnswer(i -> {
            MedicalRecord r = i.getArgument(0);
            r.setId(33L);
            return r;
        });

        var created = service.create(doc1, new ClinicalRecordRequest(10L, null, "Flu", "Rest", "Water", "Notes"));
        assertEquals(20L, created.record().doctorId());

        MedicalRecord existing = new MedicalRecord(10L, 20L, null, "Flu", "Rest", "Water", "Notes");
        existing.setId(33L);
        when(records.findById(33L)).thenReturn(Optional.of(existing));

        assertThrows(AccessDeniedException.class, () -> service.update(
                doc2, 33L, new ClinicalRecordRequest(10L, null, "Hacked", null, null, null)));
        assertThrows(AccessDeniedException.class, () -> service.delete(doc2, 33L));
    }

    @Test
    void reportingServiceUsesAggregateCountsAndGeneratesPdfAndCsv() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        MedicalRecordRepository medicalRecords = mock(MedicalRecordRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        UserRepository users = mock(UserRepository.class);
        DoctorRepository doctors = mock(DoctorRepository.class);
        AppointmentService appointmentService = mock(AppointmentService.class);

        when(users.count()).thenReturn(5L);
        when(doctors.count()).thenReturn(2L);
        when(appointments.count()).thenReturn(8L);
        when(medicalRecords.count()).thenReturn(4L);
        when(payments.count()).thenReturn(3L);
        when(appointments.countByStatus(any())).thenReturn(2L);
        when(payments.countByStatus(any())).thenReturn(1L);
        when(appointments.countAppointmentsBySpecialization()).thenReturn(List.<Object[]>of(new Object[]{"Cardiology", 4L}));
        when(payments.sumCompletedRevenueByMonth()).thenReturn(List.<Object[]>of(new Object[]{"2026-12", new BigDecimal("500.00")}));
        when(payments.sumCompletedRevenueByPatient()).thenReturn(List.<Object[]>of(new Object[]{10L, new BigDecimal("500.00")}));
        when(payments.sumCompletedRevenueByDoctor()).thenReturn(List.<Object[]>of(new Object[]{20L, new BigDecimal("500.00")}));
        when(appointments.countDailyAppointmentsSince(any())).thenReturn(List.of());
        when(payments.countPendingPaymentsSince(any())).thenReturn(List.of());

        ReportingService reporting = new ReportingService(
                appointments, medicalRecords, payments, users, doctors, appointmentService);

        var stats = reporting.getDashboardStats();
        assertEquals(5L, stats.get("patientsCount"));
        assertEquals(2L, stats.get("doctorsCount"));
        assertTrue(new String(reporting.generateCsvSummary()).contains("Patients,5"));
        byte[] pdf = reporting.generatePdfSummary();
        assertTrue(pdf.length > 100);
        assertEquals("%PDF", new String(pdf, 0, 4));
    }
}

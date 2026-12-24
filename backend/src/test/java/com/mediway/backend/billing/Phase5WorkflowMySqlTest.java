package com.mediway.backend.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediway.backend.DisposableMySqlGuard;
import com.mediway.backend.audit.AuditEvent;
import com.mediway.backend.audit.AuditEventRepository;
import com.mediway.backend.clinical.MedicalRecordRevisionRepository;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.identity.AccountService;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.ReceiptRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.scheduling.AppointmentSlotRepository;
import com.mediway.backend.scheduling.BookingIdempotencyRepository;
import com.mediway.backend.scheduling.DoctorAvailabilityRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("mysql")
@ContextConfiguration(initializers = DisposableMySqlGuard.class)
class Phase5WorkflowMySqlTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AccountService accountService;
    @Autowired AccountRepository accounts;
    @Autowired UserRepository patients;
    @Autowired DoctorRepository doctors;
    @Autowired AppointmentRepository appointments;
    @Autowired MedicalRecordRepository records;
    @Autowired MedicalRecordRevisionRepository revisions;
    @Autowired PaymentRepository payments;
    @Autowired ReceiptRepository receipts;
    @Autowired AppointmentSlotRepository slots;
    @Autowired DoctorAvailabilityRepository availabilities;
    @Autowired BookingIdempotencyRepository idempotencyKeys;
    @Autowired AuditEventRepository auditEvents;

    @BeforeEach
    void clearDatabase() {
        SecurityContextHolder.clearContext();
        auditEvents.deleteAll();
        receipts.deleteAll();
        payments.deleteAll();
        revisions.deleteAll();
        records.deleteAll();
        idempotencyKeys.deleteAll();
        appointments.deleteAll();
        slots.deleteAll();
        availabilities.deleteAll();
        accounts.deleteAll();
        patients.deleteAll();
        doctors.deleteAll();
    }

    class Client {
        MockHttpSession session;
        String token;

        Client() throws Exception { csrf(); }

        void csrf() throws Exception {
            var req = get("/auth/csrf");
            if (session != null && !session.isInvalid()) {
                req.session(session);
            }
            var result = mvc.perform(req).andExpect(status().isOk()).andReturn();
            session = (MockHttpSession) result.getRequest().getSession(false);
            token = json.readTree(result.getResponse().getContentAsString()).get("token").asText();
        }

        void registerPatient(String email) throws Exception {
            postJson("/auth/register",
                    Map.of("fullName", "Workflow Patient", "email", email, "password", "test-password-123"))
                    .andExpect(status().isCreated());
        }

        void login(String email) throws Exception {
            postJson("/auth/login", Map.of("email", email, "password", "test-password-123"))
                    .andExpect(status().isOk());
            csrf();
        }

        ResultActions postJson(String path, Object body) throws Exception {
            return mvc.perform(post(path).session(session).header("X-CSRF-TOKEN", token)
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
        }

        ResultActions putJson(String path, Object body) throws Exception {
            return mvc.perform(put(path).session(session).header("X-CSRF-TOKEN", token)
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
        }

        ResultActions getJson(String path) throws Exception {
            return mvc.perform(get(path).session(session));
        }
    }

    @Test
    void fullConsultationClinicalCorrectionAuditBillingIdempotencyAndReconciliationWorkflow() throws Exception {
        Account doc = accountService.provision("Dr. Clinician", "clinician@example.org", "test-password-123",
                Account.Role.DOCTOR, "Cardiology");
        accountService.provision("Other Doctor", "stranger-doc@example.org", "test-password-123",
                Account.Role.DOCTOR, "General");
        accountService.provision("Admin", "admin-p5@example.org", "test-password-123",
                Account.Role.ADMIN, null);

        Client patient = new Client();
        patient.registerPatient("journey@example.org");
        patient.login("journey@example.org");

        Client clinician = new Client();
        clinician.login("clinician@example.org");

        Client otherDoctor = new Client();
        otherDoctor.login("stranger-doc@example.org");

        Client admin = new Client();
        admin.login("admin-p5@example.org");

        String monday = LocalDate.now().plusWeeks(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).toString();
        var bookingRes = patient.postJson("/api/v1/appointments", Map.of(
                "doctorId", doc.getProfileId(),
                "appointmentDate", monday,
                "appointmentTime", "10:00",
                "reason", "Chest tightness")).andExpect(status().isOk()).andReturn();
        JsonNode bookingJson = json.readTree(bookingRes.getResponse().getContentAsString());
        long appointmentId = bookingJson.get("id").asLong();
        long patientId = bookingJson.get("patientId").asLong();

        // Treating clinician records initial consultation note linked to appointment
        var createdRec = clinician.postJson("/api/v1/medical-records", Map.of(
                "patientId", patientId,
                "appointmentId", appointmentId,
                "diagnosis", "CONTAINS-SENSITIVE-DX-1",
                "treatment", "Rest and hydration",
                "prescription", "Tab Acetaminophen 500mg PRN",
                "notes", "Follow up in 2 weeks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.record.currentRevision").value(1))
                .andExpect(jsonPath("$.record.appointmentId").value(appointmentId))
                .andReturn();
        long recordId = json.readTree(createdRec.getResponse().getContentAsString()).get("record").get("id").asLong();

        // Non-treating doctor denied access to clinical record and history
        otherDoctor.getJson("/api/v1/medical-records/" + recordId).andExpect(status().isForbidden());
        otherDoctor.getJson("/api/v1/medical-records/" + recordId + "/history").andExpect(status().isForbidden());

        // Clinician corrects clinical record (v2) - original snapshot must remain in history
        clinician.putJson("/api/v1/medical-records/" + recordId, Map.of(
                "patientId", patientId,
                "appointmentId", appointmentId,
                "diagnosis", "CORRECTED-DX-2",
                "treatment", "Beta-blocker therapy",
                "prescription", "Metoprolol 25mg daily",
                "notes", "Updated after ECG review",
                "correctionReason", "Updated post-ECG finding"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.record.currentRevision").value(2))
                .andExpect(jsonPath("$.record.correctionReason").value("Updated post-ECG finding"));

        // Patient reads permitted current record + full immutable revision history + appointment link
        patient.getJson("/api/v1/medical-records/" + recordId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("CORRECTED-DX-2"));
        patient.getJson("/api/v1/medical-records/appointment/" + appointmentId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(recordId));
        patient.getJson("/api/v1/medical-records/" + recordId + "/history")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].revisionNumber").value(1))
                .andExpect(jsonPath("$[0].action").value("CREATED"))
                .andExpect(jsonPath("$[0].diagnosis").value("CONTAINS-SENSITIVE-DX-1"))
                .andExpect(jsonPath("$[1].revisionNumber").value(2))
                .andExpect(jsonPath("$[1].action").value("CORRECTED"))
                .andExpect(jsonPath("$[1].diagnosis").value("CORRECTED-DX-2"));

        // Payment creation ignores client-supplied tampered amount & currency and visibly marks simulated mode
        var createPayRes = patient.postJson("/api/v1/payments", Map.of(
                "appointmentId", appointmentId,
                "amount", 0.01,
                "currency", "EUR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(500.00))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.providerMode").value("SIMULATED"))
                .andExpect(jsonPath("$.simulated").value(true))
                .andExpect(jsonPath("$.providerConfirmed").value(false))
                .andReturn();
        long paymentId = json.readTree(createPayRes.getResponse().getContentAsString()).get("paymentId").asLong();

        // Execute simulated payment cleanly, and verify duplicate execute callbacks are idempotent (no duplicate payment or receipt)
        var firstExec = patient.postJson("/api/v1/payments/execute",
                Map.of("paymentId", String.valueOf(paymentId), "payerId", "SIMULATED_PAYER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.simulated").value(true))
                .andExpect(jsonPath("$.providerConfirmed").value(false))
                .andExpect(jsonPath("$.receiptNumber").isNotEmpty())
                .andReturn();
        String receiptNumber = json.readTree(firstExec.getResponse().getContentAsString()).get("receiptNumber").asText();

        patient.postJson("/api/v1/payments/execute",
                Map.of("paymentId", String.valueOf(paymentId), "payerId", "SIMULATED_PAYER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.receiptNumber").value(receiptNumber));

        patient.postJson("/api/v1/payments/execute-token",
                Map.of("token", "SIM-" + paymentId, "payerId", "SIMULATED_PAYER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptNumber").value(receiptNumber));

        assertEquals(1, receipts.count(), "Duplicate callbacks must not create multiple receipts");

        // Second appointment demonstrating sandbox reconciliation after provider capture -> local failure checkpoint
        var booking2 = patient.postJson("/api/v1/appointments", Map.of(
                "doctorId", doc.getProfileId(),
                "appointmentDate", monday,
                "appointmentTime", "11:00",
                "reason", "Follow up")).andExpect(status().isOk()).andReturn();
        long appointment2Id = json.readTree(booking2.getResponse().getContentAsString()).get("id").asLong();

        Payment capturedPending = new Payment(patientId, appointment2Id, new BigDecimal("500.00"), "PAYPAL");
        capturedPending.setCurrency("USD");
        capturedPending.setProviderMode(Payment.ProviderMode.PAYPAL_SANDBOX);
        capturedPending.setProviderConfirmed(true);
        capturedPending.setTransactionId("SANDBOX-SALE-9001");
        capturedPending.setPaypalPaymentId("PAYID-RECON-9001");
        capturedPending.setStatus(Payment.Status.PENDING);
        capturedPending.setReconciliationStatus(Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING);
        capturedPending = payments.saveAndFlush(capturedPending);

        admin.postJson("/api/v1/admin/payments/reconcile", Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingFound").value(1))
                .andExpect(jsonPath("$.reconciled").value(1))
                .andExpect(jsonPath("$.failed").value(0));

        Payment afterReconcile = payments.findById(capturedPending.getId()).orElseThrow();
        assertEquals(Payment.Status.COMPLETED, afterReconcile.getStatus());
        assertEquals(Payment.ReconciliationStatus.RECONCILED, afterReconcile.getReconciliationStatus());
        assertTrue(receipts.findByPaymentId(afterReconcile.getId()).isPresent());
        assertEquals(Appointment.Status.COMPLETED, appointments.findById(appointment2Id).orElseThrow().getStatus());

        // Audit endpoint restricted to ADMIN and contains zero clinical diagnosis/prescription payloads
        patient.getJson("/api/v1/admin/audit-events").andExpect(status().isForbidden());
        clinician.getJson("/api/v1/admin/audit-events").andExpect(status().isForbidden());
        admin.getJson("/api/v1/admin/audit-events")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        List<AuditEvent> allAudit = auditEvents.findAll();
        assertTrue(allAudit.stream().anyMatch(e -> "MEDICAL_RECORD_CREATED".equals(e.getAction())));
        assertTrue(allAudit.stream().anyMatch(e -> "MEDICAL_RECORD_CORRECTED".equals(e.getAction())));
        assertTrue(allAudit.stream().anyMatch(e -> "PAYMENT_RECONCILED".equals(e.getAction())));
        for (AuditEvent event : allAudit) {
            if (event.getMetadataSummary() != null) {
                assertFalse(event.getMetadataSummary().contains("SENSITIVE-DX"));
                assertFalse(event.getMetadataSummary().contains("CORRECTED-DX"));
                assertFalse(event.getMetadataSummary().contains("Metoprolol"));
            }
        }
    }
}

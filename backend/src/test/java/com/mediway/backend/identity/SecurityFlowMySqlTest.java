package com.mediway.backend.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediway.backend.DisposableMySqlGuard;
import com.mediway.backend.audit.AuditEventRepository;
import com.mediway.backend.clinical.MedicalRecordRevisionRepository;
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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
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
class SecurityFlowMySqlTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AccountService service;
    @Autowired AccountRepository accounts;
    @Autowired UserRepository patients;
    @Autowired DoctorRepository doctors;
    @Autowired AppointmentRepository appointments;
    @Autowired MedicalRecordRepository records;
    @Autowired PaymentRepository payments;
    @Autowired ReceiptRepository receipts;
    @Autowired BookingIdempotencyRepository idempotencyKeys;
    @Autowired AppointmentSlotRepository slots;
    @Autowired DoctorAvailabilityRepository availabilities;
    @Autowired MedicalRecordRevisionRepository recordRevisions;
    @Autowired AuditEventRepository auditEvents;

    @BeforeEach
    void clearDisposableDatabase() {
        SecurityContextHolder.clearContext();
        auditEvents.deleteAll();
        receipts.deleteAll();
        payments.deleteAll();
        recordRevisions.deleteAll();
        records.deleteAll();
        idempotencyKeys.deleteAll();
        appointments.deleteAll();
        slots.deleteAll();
        availabilities.deleteAll();
        accounts.deleteAll();
        patients.deleteAll();
        doctors.deleteAll();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    class Client {
        MockHttpSession session;
        String token;

        Client() throws Exception { csrf(); }

        void csrf() throws Exception {
            var request = get("/auth/csrf");
            if (session != null && !session.isInvalid()) {
                request.session(session);
            }
            var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
            session = (MockHttpSession) result.getRequest().getSession(false);
            token = json.readTree(result.getResponse().getContentAsString()).get("token").asText();
        }

        ResultActions postJson(String path, Object value) throws Exception {
            return mvc.perform(post(path).session(session).header("X-CSRF-TOKEN", token)
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(value)));
        }

        ResultActions putJson(String path, Object value) throws Exception {
            return mvc.perform(put(path).session(session).header("X-CSRF-TOKEN", token)
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(value)));
        }

        void login(String email) throws Exception {
            postJson("/auth/login", Map.of("email", email, "password", "test-password-123"))
                    .andExpect(status().isOk());
            csrf();
        }

        JsonNode register(String email) throws Exception {
            return json.readTree(postJson("/auth/register",
                    Map.of("fullName", "Test Patient", "email", email, "password", "test-password-123", "role", "ADMIN"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.role").value("PATIENT"))
                    .andReturn().getResponse().getContentAsString());
        }

        ResultActions getJson(String path) throws Exception {
            return mvc.perform(get(path).session(session));
        }
    }

    @Test
    void loginRolesOwnershipAndLegacyBypassProtection() throws Exception {
        mvc.perform(get("/appointments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/appointments")).andExpect(status().isUnauthorized());

        Client first = new Client();
        var patient = first.register("first@example.org");
        first.login("first@example.org");

        Client second = new Client();
        second.register("second@example.org");
        second.login("second@example.org");

        Account doc = service.provision("Doctor One", "doctor@example.org", "test-password-123", Account.Role.DOCTOR, "General");
        service.provision("Doctor Two", "other@example.org", "test-password-123", Account.Role.DOCTOR, "General");
        service.provision("Admin", "admin@example.org", "test-password-123", Account.Role.ADMIN, null);

        Client clinician = new Client();
        clinician.login("doctor@example.org");
        Client other = new Client();
        other.login("other@example.org");
        Client admin = new Client();
        admin.login("admin@example.org");

        first.getJson("/admin/users").andExpect(status().isForbidden());
        admin.getJson("/admin/users").andExpect(status().isOk()).andExpect(jsonPath("$[0].passwordHash").doesNotExist());
        admin.getJson("/api/v1/admin/users/paged?page=0&size=5").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5));

        first.postJson("/admin/doctors", Map.of()).andExpect(status().isForbidden());
        admin.postJson("/admin/doctors",
                Map.of("name", "Third Doctor", "email", "third@example.org", "password", "test-password-123", "specialization", "General"))
                .andExpect(status().isOk());

        var result = first.postJson("/appointments",
                Map.of("doctorId", doc.getProfileId(), "patientId", 999999, "appointmentDate", "2099-01-01", "appointmentTime", "10:00", "reason", "Test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientId").value(patient.get("id").asLong()))
                .andExpect(jsonPath("$.isPaid").value(false))
                .andReturn();
        long appointment = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        second.getJson("/appointments/" + appointment).andExpect(status().isForbidden());
        other.getJson("/appointments/" + appointment).andExpect(status().isForbidden());
        clinician.getJson("/appointments/" + appointment).andExpect(status().isOk());
        clinician.getJson("/api/v1/appointments/paged?page=0&size=10").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
        clinician.getJson("/patients").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        other.getJson("/patients").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        second.getJson("/appointments").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get("/profile").session(first.session).header("X-User-Id", "999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(patient.get("id").asLong()));
        second.getJson("/patients/" + patient.get("id").asLong()).andExpect(status().isForbidden());

        first.postJson("/medical-records", Map.of("patientId", patient.get("id").asLong())).andExpect(status().isForbidden());
        var saved = clinician.postJson("/medical-records",
                Map.of("patientId", patient.get("id").asLong(), "appointmentId", appointment, "diagnosis", "Synthetic record", "doctorId", 999))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.record.doctorId").value(doc.getProfileId()))
                .andReturn();
        long record = json.readTree(saved.getResponse().getContentAsString()).get("record").get("id").asLong();

        for (String prefix : List.of("/medical-records/", "/api/medical-records/", "/api/v1/medical-records/")) {
            first.getJson(prefix + record).andExpect(status().isOk());
            second.getJson(prefix + record).andExpect(status().isForbidden());
            other.getJson(prefix + record).andExpect(status().isForbidden());
        }

        mvc.perform(put("/medical-records/" + record).session(other.session).header("X-CSRF-TOKEN", other.token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"diagnosis\":\"overwrite\"}"))
                .andExpect(status().isForbidden());

        second.postJson("/paypal/create", Map.of("appointmentId", appointment, "amount", 1)).andExpect(status().isForbidden());
        var paymentResult = first.postJson("/paypal/create", Map.of("appointmentId", appointment, "amount", 1))
                .andExpect(status().isOk()).andReturn();
        long paymentId = json.readTree(paymentResult.getResponse().getContentAsString()).get("paymentId").asLong();
        assertEquals(0, new BigDecimal("500.00").compareTo(payments.findById(paymentId).orElseThrow().getAmount()));

        second.postJson("/paypal/execute", Map.of("paymentId", paymentId, "payerId", "SYNTHETIC")).andExpect(status().isForbidden());
        second.postJson("/paypal/execute-token", Map.of("token", "SIM-" + paymentId, "payerId", "SYNTHETIC")).andExpect(status().isForbidden());
        second.postJson("/paypal/cancel", Map.of("paymentId", paymentId)).andExpect(status().isForbidden());

        first.postJson("/paypal/execute", Map.of("paymentId", paymentId, "payerId", "SYNTHETIC")).andExpect(status().isOk());
        first.postJson("/payments/" + paymentId + "/generate-receipt", Map.of()).andExpect(status().isOk());
        first.getJson("/payments/receipt/payment/" + paymentId).andExpect(status().isOk());
        second.getJson("/payments/receipt/payment/" + paymentId).andExpect(status().isForbidden());
        second.postJson("/payments/" + paymentId + "/generate-receipt", Map.of()).andExpect(status().isForbidden());

        // Reporting & admin appointment status JSON contract
        first.getJson("/reports/dashboard").andExpect(status().isForbidden());
        admin.getJson("/reports/dashboard").andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentsCount").value(1))
                .andExpect(jsonPath("$.paymentsByStatus.completed").value(1));
        admin.getJson("/reports/summary/csv").andExpect(status().isOk());
        admin.getJson("/admin/reports/summary/pdf").andExpect(status().isOk());

        admin.putJson("/admin/appointments/" + appointment + "/status", Map.of("status", "COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // OpenAPI docs available
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists());

        first.postJson("/patients/login", Map.of("email", "first@example.org", "password", "test-password-123")).andExpect(status().isForbidden());
        first.postJson("/patients/register", Map.of("role", "ADMIN")).andExpect(status().isForbidden());

        admin.postJson("/auth/logout", Map.of()).andExpect(status().isOk());
        assertTrue(admin.session.isInvalid());
        mvc.perform(get("/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void csrfPasswordFailureAndSessionRevocation() throws Exception {
        Client client = new Client();
        client.register("patient@example.org");
        mvc.perform(post("/auth/login").session(client.session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        client.postJson("/auth/login", Map.of("email", "patient@example.org", "password", "wrong-password"))
                .andExpect(status().isUnauthorized());
        String oldId = client.session.getId();
        client.login("patient@example.org");
        assertNotEquals(oldId, client.session.getId());

        Client otherSession = new Client();
        otherSession.login("patient@example.org");

        client.postJson("/auth/change-password",
                Map.of("currentPassword", "test-password-123", "newPassword", "replacement-password-123"))
                .andExpect(status().isOk());
        assertTrue(client.session.isInvalid());
        otherSession.getJson("/auth/me").andExpect(status().isUnauthorized());

        Client changed = new Client();
        changed.postJson("/auth/login", Map.of("email", "patient@example.org", "password", "test-password-123"))
                .andExpect(status().isUnauthorized());
        changed.postJson("/auth/login", Map.of("email", "patient@example.org", "password", "replacement-password-123"))
                .andExpect(status().isOk());
    }

    @Test
    void disabledAccountLosesItsExistingSession() throws Exception {
        Client client = new Client();
        var patient = client.register("patient@example.org");
        client.login("patient@example.org");
        service.provision("Admin", "admin@example.org", "test-password-123", Account.Role.ADMIN, null);
        Client admin = new Client();
        admin.login("admin@example.org");

        mvc.perform(delete("/admin/users/" + patient.get("accountId").asLong())
                .session(admin.session).header("X-CSRF-TOKEN", admin.token))
                .andExpect(status().isOk());
        client.getJson("/auth/me").andExpect(status().isUnauthorized());

        Client denied = new Client();
        denied.postJson("/auth/login", Map.of("email", "patient@example.org", "password", "test-password-123"))
                .andExpect(status().isUnauthorized());
    }
}

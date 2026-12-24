package com.mediway.backend.scheduling;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediway.backend.DisposableMySqlGuard;
import com.mediway.backend.audit.AuditEventRepository;
import com.mediway.backend.clinical.MedicalRecordRevisionRepository;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.identity.AccountService;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.ReceiptRepository;
import com.mediway.backend.repository.UserRepository;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Tag("mysql")
@ContextConfiguration(initializers = DisposableMySqlGuard.class)
class Phase4SchedulingMySqlTest {
    @LocalServerPort
    int port;

    @Autowired ObjectMapper json;
    @Autowired AccountService accountService;
    @Autowired AccountRepository accounts;
    @Autowired UserRepository patients;
    @Autowired DoctorRepository doctors;
    @Autowired AppointmentRepository appointments;
    @Autowired MedicalRecordRepository records;
    @Autowired PaymentRepository payments;
    @Autowired ReceiptRepository receipts;
    @Autowired AppointmentSlotRepository slots;
    @Autowired DoctorAvailabilityRepository availabilities;
    @Autowired BookingIdempotencyRepository idempotencyKeys;
    @Autowired MedicalRecordRevisionRepository recordRevisions;
    @Autowired AuditEventRepository auditEvents;

    @BeforeEach
    void cleanDisposableDatabase() {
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

    private final class HttpSessionClient {
        private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        private String csrfToken;

        private URI uri(String path) {
            return URI.create("http://127.0.0.1:" + port + path);
        }

        void refreshCsrf() throws Exception {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            csrfToken = json.readTree(response.body()).get("token").asText();
        }

        HttpResponse<String> get(String path) throws Exception {
            return http.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> postJson(String path, Object body, String idempotencyKey) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                    .header("Content-Type", "application/json")
                    .header("X-CSRF-TOKEN", csrfToken);
            if (idempotencyKey != null) {
                builder.header("Idempotency-Key", idempotencyKey);
            }
            return http.send(
                    builder.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> putJson(String path, Object body, String idempotencyKey) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                    .header("Content-Type", "application/json")
                    .header("X-CSRF-TOKEN", csrfToken);
            if (idempotencyKey != null) {
                builder.header("Idempotency-Key", idempotencyKey);
            }
            return http.send(
                    builder.PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> delete(String path) throws Exception {
            return http.send(
                    HttpRequest.newBuilder(uri(path))
                            .header("X-CSRF-TOKEN", csrfToken)
                            .DELETE()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        void registerAndLoginPatient(String email) throws Exception {
            refreshCsrf();
            HttpResponse<String> reg = postJson("/auth/register",
                    Map.of("fullName", "Patient " + email, "email", email, "password", "test-password-123"), null);
            assertEquals(201, reg.statusCode(), reg.body());
            login(email);
        }

        void login(String email) throws Exception {
            if (csrfToken == null) {
                refreshCsrf();
            }
            HttpResponse<String> res = postJson("/auth/login",
                    Map.of("email", email, "password", "test-password-123"), null);
            assertEquals(200, res.statusCode(), res.body());
            refreshCsrf();
        }
    }

    @Test
    void concurrentBookingsYieldSingleActiveReservationAndCancellationReleasesSlot() throws Exception {
        Account doctorAccount = accountService.provision(
                "Dr. Concurrent", "doc-concurrent@example.org", "test-password-123",
                Account.Role.DOCTOR, "Cardiology");
        Long doctorId = doctorAccount.getProfileId();

        LocalDate targetMonday = LocalDate.now().plusWeeks(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        String dateStr = targetMonday.toString();

        int contenderCount = 8;
        List<HttpSessionClient> clients = new ArrayList<>();
        for (int i = 0; i < contenderCount; i++) {
            HttpSessionClient client = new HttpSessionClient();
            client.registerAndLoginPatient("contender-" + i + "@example.org");
            clients.add(client);
        }

        CountDownLatch ready = new CountDownLatch(contenderCount);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(contenderCount);
        List<Future<HttpResponse<String>>> futures = new ArrayList<>();

        for (int i = 0; i < contenderCount; i++) {
            final int index = i;
            futures.add(pool.submit((Callable<HttpResponse<String>>) () -> {
                ready.countDown();
                start.await();
                return clients.get(index).postJson("/api/v1/appointments", Map.of(
                        "doctorId", doctorId,
                        "appointmentDate", dateStr,
                        "appointmentTime", "10:00",
                        "reason", "Parallel race " + index), null);
            }));
        }

        ready.await();
        start.countDown();

        int successes = 0;
        int conflicts = 0;
        int winnerIndex = -1;
        long winningAppointmentId = -1;
        long slotId = -1;

        for (int i = 0; i < contenderCount; i++) {
            HttpResponse<String> response = futures.get(i).get();
            if (response.statusCode() == 200) {
                successes++;
                winnerIndex = i;
                JsonNode body = json.readTree(response.body());
                winningAppointmentId = body.get("id").asLong();
                slotId = body.get("slotId").asLong();
            } else if (response.statusCode() == 409) {
                conflicts++;
                JsonNode err = json.readTree(response.body());
                assertEquals("SLOT_UNAVAILABLE", err.get("reasonCode").asText());
                assertTrue(err.has("availableSlots") && err.get("availableSlots").isArray());
            } else {
                fail("Unexpected HTTP status " + response.statusCode() + ": " + response.body());
            }
        }
        pool.shutdownNow();

        assertEquals(1, successes, "Exactly one concurrent contender may reserve the slot");
        assertEquals(contenderCount - 1, conflicts, "All other contenders must receive 409 Conflict");
        assertTrue(slotId > 0);
        assertEquals(1, appointments.count());

        AppointmentSlot slot = slots.findById(slotId).orElseThrow();
        assertEquals(AppointmentSlot.Status.RESERVED, slot.getStatus());

        // Winner cancels: slot returns to AVAILABLE while appointment history stays CANCELLED
        HttpResponse<String> cancelRes = clients.get(winnerIndex).delete("/api/v1/appointments/" + winningAppointmentId);
        assertEquals(200, cancelRes.statusCode(), cancelRes.body());
        JsonNode cancelledNode = json.readTree(cancelRes.body());
        assertEquals("CANCELLED", cancelledNode.get("status").asText());

        Appointment history = appointments.findById(winningAppointmentId).orElseThrow();
        assertEquals(Appointment.Status.CANCELLED, history.getStatus());
        assertNull(history.getActiveSlotId());
        assertEquals(slotId, history.getSlotId());
        assertEquals(AppointmentSlot.Status.AVAILABLE, slots.findById(slotId).orElseThrow().getStatus());

        // Another patient can now book the freed slot reusing the same AppointmentSlot
        int nextPatientIdx = (winnerIndex + 1) % contenderCount;
        HttpResponse<String> rebook = clients.get(nextPatientIdx).postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId,
                "appointmentDate", dateStr,
                "appointmentTime", "10:00",
                "reason", "Rebooked after cancel"), null);
        assertEquals(200, rebook.statusCode(), rebook.body());
        JsonNode rebookedNode = json.readTree(rebook.body());
        assertEquals(slotId, rebookedNode.get("slotId").asLong());
        assertEquals(2, appointments.count(), "Original cancelled booking must remain in history");
    }

    @Test
    void atomicReschedulingIdempotencyScheduleRulesAndStateTransitions() throws Exception {
        Account doctorAccount = accountService.provision(
                "Dr. Schedule", "doc-schedule@example.org", "test-password-123",
                Account.Role.DOCTOR, "Neurology");
        Long doctorId = doctorAccount.getProfileId();

        HttpSessionClient doctorClient = new HttpSessionClient();
        doctorClient.login("doc-schedule@example.org");

        // Configure custom 60-minute schedule on Mondays (10:00 - 13:00), inactive on other days
        HttpResponse<String> updateAvail = doctorClient.putJson(
                "/api/v1/doctors/" + doctorId + "/availability",
                Map.of("rules", List.of(Map.of(
                        "dayOfWeek", "MONDAY",
                        "active", true,
                        "startTime", "10:00",
                        "endTime", "13:00",
                        "slotDurationMinutes", 60))),
                null);
        assertEquals(200, updateAvail.statusCode(), updateAvail.body());
        JsonNode availJson = json.readTree(updateAvail.body());
        assertEquals("UTC", availJson.get("clinicTimezone").asText());

        LocalDate nextMonday = LocalDate.now().plusWeeks(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        LocalDate tuesday = nextMonday.plusDays(1);
        String mondayStr = nextMonday.toString();

        // Check slots discovery endpoint
        HttpResponse<String> mondaySlots = doctorClient.get("/api/v1/doctors/" + doctorId + "/slots?date=" + mondayStr);
        assertEquals(200, mondaySlots.statusCode(), mondaySlots.body());
        JsonNode slotsBody = json.readTree(mondaySlots.body());
        assertEquals(60, slotsBody.get("slotDurationMinutes").asInt());
        assertEquals(3, slotsBody.get("slots").size()); // 10:00, 11:00, 12:00

        HttpSessionClient patientA = new HttpSessionClient();
        patientA.registerAndLoginPatient("patient-a@example.org");
        HttpSessionClient patientB = new HttpSessionClient();
        patientB.registerAndLoginPatient("patient-b@example.org");

        // Invalid day & invalid slot alignment rejected
        assertEquals(400, patientA.postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId, "appointmentDate", tuesday.toString(), "appointmentTime", "10:00"), null).statusCode());
        assertEquals(400, patientA.postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId, "appointmentDate", mondayStr, "appointmentTime", "10:30"), null).statusCode());

        // Scoped idempotency: repeated submission returns exact same appointment, mismatched payload yields 409
        String idemKey = "idem-" + UUID.randomUUID();
        HttpResponse<String> firstBook = patientA.postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId, "appointmentDate", mondayStr, "appointmentTime", "10:00", "reason", "Consult"),
                idemKey);
        assertEquals(200, firstBook.statusCode(), firstBook.body());
        long apptAId = json.readTree(firstBook.body()).get("id").asLong();
        long slot10Id = json.readTree(firstBook.body()).get("slotId").asLong();

        HttpResponse<String> retryBook = patientA.postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId, "appointmentDate", mondayStr, "appointmentTime", "10:00", "reason", "Consult"),
                idemKey);
        assertEquals(200, retryBook.statusCode(), retryBook.body());
        assertEquals(apptAId, json.readTree(retryBook.body()).get("id").asLong());
        assertEquals(1, appointments.count());

        // Reusing same key for a different slot fails with 409 Conflict
        HttpResponse<String> mismatch = patientA.postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId, "appointmentDate", mondayStr, "appointmentTime", "11:00", "reason", "Consult"),
                idemKey);
        assertEquals(409, mismatch.statusCode(), mismatch.body());

        // Patient B using the SAME idempotency string succeeds because keys are scoped by actor
        HttpResponse<String> patientBBook = patientB.postJson("/api/v1/appointments", Map.of(
                "doctorId", doctorId, "appointmentDate", mondayStr, "appointmentTime", "11:00", "reason", "B Visit"),
                idemKey);
        assertEquals(200, patientBBook.statusCode(), patientBBook.body());
        long apptBId = json.readTree(patientBBook.body()).get("id").asLong();
        assertNotEquals(apptAId, apptBId);

        // Concurrent identical retries with shared key create only 1 appointment (on slot 12:00)
        // Wait: first test failed reschedule atomicity before occupying 12:00!
        HttpResponse<String> failedReschedule = patientA.putJson("/api/v1/appointments/" + apptAId + "/reschedule",
                Map.of("appointmentDate", mondayStr, "appointmentTime", "11:00", "reason", "Switch"), null);
        assertEquals(409, failedReschedule.statusCode(), failedReschedule.body());

        // Verify original appointment A and slot 10:00 stayed intact after failed reschedule
        Appointment intactA = appointments.findById(apptAId).orElseThrow();
        assertEquals(LocalDateTime.of(nextMonday, LocalTime.of(10, 0)), intactA.getAppointmentDate());
        assertEquals(slot10Id, intactA.getActiveSlotId());
        assertEquals(AppointmentSlot.Status.RESERVED, slots.findById(slot10Id).orElseThrow().getStatus());

        // Atomic reschedule to 12:00 moves A to 12:00 and releases 10:00
        HttpResponse<String> goodReschedule = patientA.putJson("/api/v1/appointments/" + apptAId + "/reschedule",
                Map.of("appointmentDate", mondayStr, "appointmentTime", "12:00", "reason", "Afternoon works"),
                "resched-1");
        assertEquals(200, goodReschedule.statusCode(), goodReschedule.body());
        JsonNode movedNode = json.readTree(goodReschedule.body());
        long slot12Id = movedNode.get("slotId").asLong();
        assertNotEquals(slot10Id, slot12Id);
        assertEquals(AppointmentSlot.Status.AVAILABLE, slots.findById(slot10Id).orElseThrow().getStatus());
        assertEquals(AppointmentSlot.Status.RESERVED, slots.findById(slot12Id).orElseThrow().getStatus());

        // Retrying reschedule with same Idempotency-Key returns same state cleanly
        HttpResponse<String> retryReschedule = patientA.putJson("/api/v1/appointments/" + apptAId + "/reschedule",
                Map.of("appointmentDate", mondayStr, "appointmentTime", "12:00", "reason", "Afternoon works"),
                "resched-1");
        assertEquals(200, retryReschedule.statusCode(), retryReschedule.body());

        // State machine: Patient cannot COMPLETE; Doctor completes; completed cannot cancel or reschedule
        assertEquals(403, patientA.putJson("/api/v1/appointments/" + apptAId + "/status",
                Map.of("status", "COMPLETED"), null).statusCode());
        assertEquals(200, doctorClient.putJson("/api/v1/appointments/" + apptAId + "/status",
                Map.of("status", "COMPLETED"), null).statusCode());
        assertEquals(AppointmentSlot.Status.RESERVED, slots.findById(slot12Id).orElseThrow().getStatus());

        assertEquals(409, doctorClient.putJson("/api/v1/appointments/" + apptAId + "/status",
                Map.of("status", "CANCELLED", "reason", "Too late"), null).statusCode());
        assertEquals(409, patientA.delete("/api/v1/appointments/" + apptAId).statusCode());
        assertEquals(409, patientA.putJson("/api/v1/appointments/" + apptAId + "/reschedule",
                Map.of("appointmentDate", mondayStr, "appointmentTime", "10:00"), null).statusCode());

        // Now test 4 concurrent identical idempotent requests for freed 10:00 slot
        int retries = 4;
        CountDownLatch ready = new CountDownLatch(retries);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(retries);
        String parallelKey = "parallel-idem-" + UUID.randomUUID();
        List<Future<HttpResponse<String>>> retryFutures = new ArrayList<>();
        for (int i = 0; i < retries; i++) {
            retryFutures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return patientA.postJson("/api/v1/appointments", Map.of(
                        "doctorId", doctorId,
                        "appointmentDate", mondayStr,
                        "appointmentTime", "10:00",
                        "reason", "Parallel retry"), parallelKey);
            }));
        }
        ready.await();
        start.countDown();

        long expectedParallelId = -1;
        for (Future<HttpResponse<String>> f : retryFutures) {
            HttpResponse<String> r = f.get();
            assertEquals(200, r.statusCode(), r.body());
            long returnedId = json.readTree(r.body()).get("id").asLong();
            if (expectedParallelId == -1) {
                expectedParallelId = returnedId;
            } else {
                assertEquals(expectedParallelId, returnedId);
            }
        }
        pool.shutdownNow();
        assertEquals(3, appointments.count());
    }
}

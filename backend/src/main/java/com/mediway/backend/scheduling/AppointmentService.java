package com.mediway.backend.scheduling;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.entity.User;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.notifications.NotificationOutboxEvent;
import com.mediway.backend.notifications.OutboxRecorder;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.scheduling.AppointmentDtos.AppointmentResponse;
import com.mediway.backend.scheduling.AppointmentDtos.BookAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.RescheduleAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.SlotView;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateAppointmentStatusRequest;
import com.mediway.backend.scheduling.DoctorAvailabilityService.ResolvedSlotWindow;
import com.mediway.backend.security.AccessPolicy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentService {
    private static final int CONSULTATION_FEE = 500;
    private static final String BOOK_SCOPE = "BOOK";

    private final AppointmentRepository appointments;
    private final DoctorRepository doctors;
    private final UserRepository patients;
    private final PaymentRepository payments;
    private final AccountRepository accounts;
    private final AccessPolicy access;
    private final DoctorAvailabilityService availability;
    private final AppointmentSlotRepository slots;
    private final BookingIdempotencyRepository idempotencyKeys;
    private final OutboxRecorder outboxRecorder;

    public AppointmentService(
            AppointmentRepository appointments,
            DoctorRepository doctors,
            UserRepository patients,
            PaymentRepository payments,
            AccountRepository accounts,
            AccessPolicy access,
            DoctorAvailabilityService availability,
            AppointmentSlotRepository slots,
            BookingIdempotencyRepository idempotencyKeys) {
        this(appointments, doctors, patients, payments, accounts, access,
                availability, slots, idempotencyKeys, null);
    }

    @Autowired
    public AppointmentService(
            AppointmentRepository appointments,
            DoctorRepository doctors,
            UserRepository patients,
            PaymentRepository payments,
            AccountRepository accounts,
            AccessPolicy access,
            DoctorAvailabilityService availability,
            AppointmentSlotRepository slots,
            BookingIdempotencyRepository idempotencyKeys,
            OutboxRecorder outboxRecorder) {
        this.appointments = appointments;
        this.doctors = doctors;
        this.patients = patients;
        this.payments = payments;
        this.accounts = accounts;
        this.access = access;
        this.availability = availability;
        this.slots = slots;
        this.idempotencyKeys = idempotencyKeys;
        this.outboxRecorder = outboxRecorder;
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> listForCaller(AccountPrincipal caller) {
        List<Appointment> results = access.admin(caller)
                ? appointments.findAll()
                : caller.role() == Account.Role.DOCTOR
                        ? appointments.findByDoctorIdOrderByAppointmentDateDesc(caller.profileId())
                        : appointments.findByPatientIdOrderByAppointmentDateDesc(caller.profileId());
        return toResponses(results);
    }

    @Transactional(readOnly = true)
    public Page<AppointmentResponse> listPagedForCaller(AccountPrincipal caller, Pageable pageable) {
        Page<Appointment> page = access.admin(caller)
                ? appointments.findAllByOrderByAppointmentDateDesc(pageable)
                : caller.role() == Account.Role.DOCTOR
                        ? appointments.findByDoctorIdOrderByAppointmentDateDesc(caller.profileId(), pageable)
                        : appointments.findByPatientIdOrderByAppointmentDateDesc(caller.profileId(), pageable);
        List<AppointmentResponse> enriched = toResponses(page.getContent());
        Map<Long, AppointmentResponse> byId = enriched.stream()
                .collect(Collectors.toMap(AppointmentResponse::id, Function.identity()));
        return page.map(a -> byId.get(a.getId()));
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> listForDoctor(AccountPrincipal caller, Long doctorId) {
        access.require(access.admin(caller)
                || (caller.role() == Account.Role.DOCTOR && doctorId.equals(caller.profileId())));
        return toResponses(appointments.findByDoctorIdOrderByAppointmentDateDesc(doctorId));
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getOne(AccountPrincipal caller, Long appointmentId) {
        return toResponse(access.appointment(caller, appointmentId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponse book(AccountPrincipal caller, BookAppointmentRequest booking) {
        return book(caller, booking, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponse book(
            AccountPrincipal caller, BookAppointmentRequest booking, String idempotencyKeyHeader) {
        LocalDate date = parseDate(booking.appointmentDate());
        LocalTime requestedTime = parseTime(booking.appointmentTime());
        String resolvedKey = normalizeIdempotencyKey(idempotencyKeyHeader, booking.idempotencyKey());
        String normalizedReason = normalizeReason(booking.reason());

        Doctor doctor = doctors.findByIdForUpdate(booking.doctorId())
                .orElseThrow(() -> new IllegalArgumentException("Doctor does not exist"));
        String requestHash = sha256(
                "BOOK:" + doctor.getId() + "|" + date.atTime(requestedTime) + "|"
                        + (normalizedReason == null ? "" : normalizedReason));

        if (resolvedKey != null) {
            var existing = idempotencyKeys.findByActorAccountIdAndScopeAndIdempotencyKey(
                    caller.accountId(), BOOK_SCOPE, resolvedKey);
            if (existing.isPresent()) {
                BookingIdempotencyKey record = existing.get();
                if (!record.getRequestHash().equals(requestHash)) {
                    throw new SchedulingConflictException(
                            "Idempotency key has already been used for a different booking request",
                            "IDEMPOTENCY_CONFLICT");
                }
                Appointment prior = appointments.findById(record.getAppointmentId())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                return toResponse(prior);
            }
        }

        if (!accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, doctor.getId())
                || !Boolean.TRUE.equals(doctor.getAvailable())) {
            throw new IllegalArgumentException("Doctor unavailable");
        }

        ResolvedSlotWindow window = availability.validateRequestedSlot(doctor.getId(), date, requestedTime);
        LocalDateTime now = availability.nowInClinic();
        AppointmentSlot reservedSlot = reserveSlotOrThrow(doctor, date, window, now);

        Appointment entity = new Appointment(caller.profileId(), doctor.getId(), window.slotStart(), normalizedReason);
        entity.setSlotId(reservedSlot.getId());
        entity.setActiveSlotId(reservedSlot.getId());
        entity.setSlotDurationMinutes(reservedSlot.getDurationMinutes());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        Appointment saved = appointments.saveAndFlush(entity);

        if (resolvedKey != null) {
            idempotencyKeys.saveAndFlush(new BookingIdempotencyKey(
                    caller.accountId(), BOOK_SCOPE, resolvedKey, requestHash, saved.getId(), now));
        }
        recordOutbox(NotificationOutboxEvent.EventType.APPOINTMENT_BOOKED, saved);
        return toResponse(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponse reschedule(
            AccountPrincipal caller,
            Long appointmentId,
            RescheduleAppointmentRequest request,
            String idempotencyKeyHeader) {
        LocalDate targetDate = parseDate(request.appointmentDate());
        LocalTime targetTime = parseTime(request.appointmentTime());
        String resolvedKey = normalizeIdempotencyKey(idempotencyKeyHeader, request.idempotencyKey());
        String normalizedReason = normalizeReason(request.reason());

        Appointment appointment = lockAppointment(caller, appointmentId);
        Doctor doctor = doctors.findById(appointment.getDoctorId()).orElseThrow();

        String scope = "RESCHEDULE:" + appointmentId;
        String requestHash = sha256(
                scope + "|" + targetDate + "|" + targetTime + "|"
                        + (normalizedReason == null ? "" : normalizedReason));

        if (resolvedKey != null) {
            var existing = idempotencyKeys.findByActorAccountIdAndScopeAndIdempotencyKey(
                    caller.accountId(), scope, resolvedKey);
            if (existing.isPresent()) {
                if (!existing.get().getRequestHash().equals(requestHash)) {
                    throw new SchedulingConflictException(
                            "Idempotency key has already been used for a different reschedule request",
                            "IDEMPOTENCY_CONFLICT");
                }
                return toResponse(appointment);
            }
        }

        if (appointment.getStatus() != Appointment.Status.SCHEDULED) {
            throw new SchedulingConflictException(
                    "Only scheduled appointments can be rescheduled",
                    "INVALID_STATUS_TRANSITION");
        }
        ResolvedSlotWindow window = availability.validateRequestedSlot(doctor.getId(), targetDate, targetTime);
        if (window.slotStart().equals(appointment.getAppointmentDate())) {
            List<SlotView> availableSlots = availability.listBookableSlots(
                    doctor.getId(), targetDate, Boolean.TRUE.equals(doctor.getAvailable()));
            throw new SchedulingConflictException(
                    "Appointment is already scheduled for the selected slot",
                    "SAME_SLOT",
                    doctor.getId(),
                    targetDate,
                    availableSlots);
        }

        LocalDateTime now = availability.nowInClinic();
        AppointmentSlot newSlot = reserveSlotOrThrow(doctor, targetDate, window, now);
        Long previousSlotId = appointment.getSlotId();

        appointment.setSlotId(newSlot.getId());
        appointment.setActiveSlotId(newSlot.getId());
        appointment.setAppointmentDate(window.slotStart());
        appointment.setSlotDurationMinutes(newSlot.getDurationMinutes());
        appointment.setUpdatedAt(now);
        if (normalizedReason != null) {
            appointment.setNotes(normalizedReason);
        }
        Appointment saved = appointments.saveAndFlush(appointment);

        if (previousSlotId != null && !previousSlotId.equals(newSlot.getId())) {
            slots.releaseReservedSlot(previousSlotId, now);
        }
        if (resolvedKey != null) {
            idempotencyKeys.saveAndFlush(new BookingIdempotencyKey(
                    caller.accountId(), scope, resolvedKey, requestHash, saved.getId(), now));
        }
        recordOutbox(NotificationOutboxEvent.EventType.APPOINTMENT_RESCHEDULED, saved);
        return toResponse(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponse updateStatus(
            AccountPrincipal caller, Long appointmentId, UpdateAppointmentStatusRequest update) {
        Appointment appointment = lockAppointment(caller, appointmentId);
        access.require(caller.role() != Account.Role.PATIENT
                || update.status() == Appointment.Status.CANCELLED);

        Appointment.Status current = appointment.getStatus();
        Appointment.Status target = update.status();

        if (current == Appointment.Status.COMPLETED) {
            if (target == Appointment.Status.COMPLETED) {
                return toResponse(appointment);
            }
            throw new SchedulingConflictException(
                    "Completed appointments cannot transition to " + target,
                    "INVALID_STATUS_TRANSITION");
        }
        if (current == Appointment.Status.CANCELLED) {
            throw new SchedulingConflictException(
                    "Cancelled appointments cannot change status",
                    "INVALID_STATUS_TRANSITION");
        }
        if (target == Appointment.Status.SCHEDULED) {
            throw new SchedulingConflictException(
                    "Appointment is already scheduled",
                    "INVALID_STATUS_TRANSITION");
        }
        if (target == Appointment.Status.CANCELLED) {
            return cancelLocked(appointment, update.reason());
        }

        appointment.setStatus(Appointment.Status.COMPLETED);
        appointment.setUpdatedAt(availability.nowInClinic());
        return toResponse(appointments.saveAndFlush(appointment));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentResponse cancel(AccountPrincipal caller, Long appointmentId) {
        Appointment appointment = lockAppointment(caller, appointmentId);
        if (appointment.getStatus() != Appointment.Status.SCHEDULED) {
            throw new SchedulingConflictException(
                    "Only scheduled appointments can be cancelled",
                    "INVALID_STATUS_TRANSITION");
        }
        return cancelLocked(appointment, null);
    }

    private Appointment lockAppointment(AccountPrincipal caller, Long appointmentId) {
        // Only read the immutable doctor ID before acquiring the doctor lock.
        Long doctorId = appointments.findDoctorId(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Appointment appointment = appointments.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.requireAppointment(caller, appointment);
        return appointment;
    }

    private AppointmentResponse cancelLocked(Appointment appointment, String reason) {
        // The appointment lock serializes this check with the provider execution checkpoint.
        boolean paymentStarted = payments.findByAppointmentIdOrderByPaymentDateDesc(appointment.getId()).stream()
                .anyMatch(payment -> payment.getStatus() == Payment.Status.COMPLETED
                        || payment.getReconciliationStatus() == Payment.ReconciliationStatus.EXECUTING
                        || payment.getReconciliationStatus() == Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING);
        if (paymentStarted) {
            throw new SchedulingConflictException("Resolve the payment before cancelling this visit", "PAYMENT_IN_PROGRESS");
        }
        LocalDateTime now = availability.nowInClinic();
        Long slotId = appointment.getSlotId();
        appointment.setStatus(Appointment.Status.CANCELLED);
        appointment.setActiveSlotId(null);
        appointment.setUpdatedAt(now);
        String trimmed = normalizeReason(reason);
        if (trimmed != null) {
            appointment.setCancellationReason(trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed);
        }
        Appointment saved = appointments.saveAndFlush(appointment);
        if (slotId != null) {
            slots.releaseReservedSlot(slotId, now);
        }
        recordOutbox(NotificationOutboxEvent.EventType.APPOINTMENT_CANCELLED, saved);
        return toResponse(saved);
    }

    private void recordOutbox(NotificationOutboxEvent.EventType eventType, Appointment appointment) {
        if (outboxRecorder != null) {
            outboxRecorder.recordAppointmentEvent(eventType, appointment, availability.clinicTimezone());
        }
    }

    private AppointmentSlot reserveSlotOrThrow(
            Doctor doctor, LocalDate date, ResolvedSlotWindow window, LocalDateTime now) {
        if (!slots.occupiedDuring(doctor.getId(), window.slotStart(), window.slotEnd()).isEmpty()) {
            throw slotConflict(doctor, date);
        }
        AppointmentSlot slot = slots.findByDoctorIdAndSlotStart(doctor.getId(), window.slotStart())
                .orElseGet(() -> slots.saveAndFlush(new AppointmentSlot(
                        doctor.getId(),
                        window.slotStart(),
                        window.slotEnd(),
                        window.durationMinutes(),
                        AppointmentSlot.Status.AVAILABLE,
                        now)));
        if (slot.getStatus() == AppointmentSlot.Status.AVAILABLE) {
            slot.setSlotEnd(window.slotEnd());
            slot.setDurationMinutes(window.durationMinutes());
        }
        if (slots.reserveAvailableSlot(slot.getId(), now) != 1) {
            throw slotConflict(doctor, date);
        }
        return slot;
    }

    private SchedulingConflictException slotConflict(Doctor doctor, LocalDate date) {
        List<SlotView> availableSlots = availability.listBookableSlots(
                doctor.getId(), date, Boolean.TRUE.equals(doctor.getAvailable()));
        return new SchedulingConflictException(
                "Selected appointment slot is already reserved or unavailable",
                "SLOT_UNAVAILABLE", doctor.getId(), date, availableSlots);
    }

    private static LocalDate parseDate(String rawDate) {
        try {
            return LocalDate.parse(rawDate.trim());
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new IllegalArgumentException("Invalid appointment date format (expected YYYY-MM-DD)");
        }
    }

    private static LocalTime parseTime(String rawTime) {
        try {
            return LocalTime.parse(rawTime.trim());
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new IllegalArgumentException("Invalid appointment time format (expected HH:mm)");
        }
    }

    private static String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        return trimmed.length() > 1000 ? trimmed.substring(0, 1000) : trimmed;
    }

    private static String normalizeIdempotencyKey(String headerKey, String bodyKey) {
        String candidate = (headerKey != null && !headerKey.isBlank()) ? headerKey : bodyKey;
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        String trimmed = candidate.trim();
        if (trimmed.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key must not exceed 128 characters");
        }
        return trimmed;
    }

    private static String sha256(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private AppointmentResponse toResponse(Appointment a) {
        return toResponses(List.of(a)).get(0);
    }

    private List<AppointmentResponse> toResponses(List<Appointment> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> doctorIds = list.stream().map(Appointment::getDoctorId).collect(Collectors.toSet());
        Set<Long> patientIds = list.stream().map(Appointment::getPatientId).collect(Collectors.toSet());
        List<Long> appointmentIds = list.stream().map(Appointment::getId).toList();

        Map<Long, Doctor> doctorMap = doctors.findAllById(doctorIds).stream()
                .collect(Collectors.toMap(Doctor::getId, Function.identity()));
        Map<Long, User> patientMap = patients.findAllById(patientIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Set<Long> paidAppointmentIds = payments.findByAppointmentIdInAndStatus(appointmentIds, Payment.Status.COMPLETED)
                .stream()
                .map(Payment::getAppointmentId)
                .collect(Collectors.toSet());

        String clinicTimezone = availability.clinicTimezone();
        return list.stream().map(a -> {
            Doctor doc = doctorMap.get(a.getDoctorId());
            User pat = patientMap.get(a.getPatientId());
            boolean paid = paidAppointmentIds.contains(a.getId());
            return new AppointmentResponse(
                    a.getId(),
                    a.getId(),
                    a.getPatientId(),
                    a.getDoctorId(),
                    a.getAppointmentDate(),
                    a.getAppointmentDate().toLocalDate(),
                    a.getAppointmentDate().toLocalTime(),
                    a.getStatus(),
                    a.getNotes(),
                    a.getNotes(),
                    CONSULTATION_FEE,
                    doc != null ? doc.getName() : null,
                    doc != null ? doc.getSpecialization() : null,
                    pat != null ? pat.getName() : null,
                    pat != null ? pat.getEmail() : null,
                    pat != null ? pat.getPhone() : null,
                    paid,
                    paid ? "COMPLETED" : "PENDING",
                    a.getSlotId(),
                    a.getSlotDurationMinutes(),
                    clinicTimezone,
                    a.getCancellationReason());
        }).toList();
    }
}

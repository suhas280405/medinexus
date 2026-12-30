package com.mediway.backend.notifications;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.User;
import com.mediway.backend.notifications.NotificationOutboxEvent.EventType;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists outbox records in the exact same database transaction as appointment state mutations.
 */
@Service
public class OutboxRecorder {
    private final NotificationOutboxRepository outbox;
    private final UserRepository patients;
    private final DoctorRepository doctors;

    public OutboxRecorder(
            NotificationOutboxRepository outbox,
            UserRepository patients,
            DoctorRepository doctors) {
        this.outbox = outbox;
        this.patients = patients;
        this.doctors = doctors;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public NotificationOutboxEvent recordAppointmentEvent(
            EventType eventType,
            Appointment appointment,
            String clinicTimezone) {
        User patient = patients.findById(appointment.getPatientId()).orElse(null);
        if (patient == null) {
            return null;
        }
        Doctor doctor = doctors.findById(appointment.getDoctorId()).orElse(null);

        LocalDateTime now = LocalDateTime.now();
        NotificationOutboxEvent event = new NotificationOutboxEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setEventType(eventType);
        event.setAppointmentId(appointment.getId());
        event.setPatientId(appointment.getPatientId());
        event.setDoctorId(appointment.getDoctorId());
        event.setRecipientEmail(patient.getEmail() == null ? "" : patient.getEmail());
        event.setRecipientName(patient.getName() != null ? patient.getName() : "Patient");
        event.setDoctorName(doctor != null ? doctor.getName() : null);
        event.setAppointmentStart(appointment.getAppointmentDate());
        event.setClinicTimezone(clinicTimezone != null && !clinicTimezone.isBlank() ? clinicTimezone : "UTC");
        event.setCorrelationId(UUID.randomUUID().toString());
        event.setStatus(NotificationOutboxEvent.Status.PENDING);
        event.setAttempts(0);
        event.setNextAttemptAt(now);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return outbox.save(event);
    }
}

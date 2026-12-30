package com.mediway.backend.notifications;

import java.time.LocalDateTime;

/**
 * Versioned internal contract shared between Spring Boot (producer) and the Go notification service (consumer).
 * Intentionally excludes clinical notes, diagnoses, prescriptions, and cancellation reasons.
 */
public record NotificationContract(
        String eventId,
        String eventType,
        Long appointmentId,
        Long patientId,
        Long doctorId,
        String recipientName,
        String doctorName,
        LocalDateTime appointmentStart,
        String clinicTimezone,
        String correlationId) {
    public static NotificationContract from(NotificationOutboxEvent event) {
        return new NotificationContract(
                event.getEventId(),
                event.getEventType().name(),
                event.getAppointmentId(),
                event.getPatientId(),
                event.getDoctorId(),
                event.getRecipientName(),
                event.getDoctorName(),
                event.getAppointmentStart(),
                event.getClinicTimezone(),
                event.getCorrelationId());
    }
}

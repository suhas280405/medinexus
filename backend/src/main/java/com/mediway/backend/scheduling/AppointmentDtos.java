package com.mediway.backend.scheduling;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.mediway.backend.entity.Appointment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public final class AppointmentDtos {
    private AppointmentDtos() { }

    public record BookAppointmentRequest(
            @NotNull Long doctorId,
            @NotBlank String appointmentDate,
            @NotBlank String appointmentTime,
            @Size(max = 1000) String reason) { }

    public record UpdateAppointmentStatusRequest(
            @NotNull Appointment.Status status,
            @Size(max = 1000) String reason) { }

    public record AppointmentResponse(
            Long id,
            Long appointmentId,
            Long patientId,
            Long doctorId,
            LocalDateTime appointmentDate,
            LocalDate date,
            LocalTime time,
            Appointment.Status status,
            String notes,
            String reason,
            int consultationFee,
            String doctorName,
            String doctorSpecialization,
            String patientName,
            String patientEmail,
            String patientPhone,
            @JsonProperty("isPaid") boolean isPaid,
            String paymentStatus) { }
}

package com.mediway.backend.scheduling;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.mediway.backend.entity.Appointment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class AppointmentDtos {
    private AppointmentDtos() { }

    public record BookAppointmentRequest(
            @NotNull Long doctorId,
            @NotBlank String appointmentDate,
            @NotBlank String appointmentTime,
            @Size(max = 1000) String reason,
            @Size(max = 128) String idempotencyKey) {
        public BookAppointmentRequest(Long doctorId, String appointmentDate, String appointmentTime, String reason) {
            this(doctorId, appointmentDate, appointmentTime, reason, null);
        }
    }

    public record RescheduleAppointmentRequest(
            @NotBlank String appointmentDate,
            @NotBlank String appointmentTime,
            @Size(max = 1000) String reason,
            @Size(max = 128) String idempotencyKey) {
        public RescheduleAppointmentRequest(String appointmentDate, String appointmentTime, String reason) {
            this(appointmentDate, appointmentTime, reason, null);
        }
    }

    public record UpdateAppointmentStatusRequest(
            @NotNull Appointment.Status status,
            @Size(max = 1000) String reason) { }

    public record SlotView(
            String startTime,
            String endTime,
            LocalDateTime slotStart,
            String status,
            boolean bookable) { }

    public record DoctorDaySlotsResponse(
            Long doctorId,
            LocalDate date,
            String clinicTimezone,
            int slotDurationMinutes,
            boolean doctorAvailable,
            List<SlotView> slots) { }

    public record AvailabilityRuleDto(
            @NotNull DayOfWeek dayOfWeek,
            boolean active,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @Min(15) @Max(60) int slotDurationMinutes) { }

    public record DoctorAvailabilityResponse(
            Long doctorId,
            String clinicTimezone,
            List<AvailabilityRuleDto> rules) { }

    public record UpdateDoctorAvailabilityRequest(
            @NotEmpty @Valid List<AvailabilityRuleDto> rules) { }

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
            String paymentStatus,
            Long slotId,
            Integer slotDurationMinutes,
            String clinicTimezone,
            String cancellationReason) { }
}

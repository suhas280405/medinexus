package com.mediway.backend.scheduling;

import com.mediway.backend.scheduling.AppointmentDtos.SlotView;
import java.time.LocalDate;
import java.util.List;

public class SchedulingConflictException extends RuntimeException {
    private final String reasonCode;
    private final Long doctorId;
    private final LocalDate date;
    private final List<SlotView> availableSlots;

    public SchedulingConflictException(String message, String reasonCode) {
        this(message, reasonCode, null, null, List.of());
    }

    public SchedulingConflictException(
            String message,
            String reasonCode,
            Long doctorId,
            LocalDate date,
            List<SlotView> availableSlots) {
        super(message);
        this.reasonCode = reasonCode;
        this.doctorId = doctorId;
        this.date = date;
        this.availableSlots = availableSlots == null ? List.of() : availableSlots;
    }

    public String getReasonCode() { return reasonCode; }
    public Long getDoctorId() { return doctorId; }
    public LocalDate getDate() { return date; }
    public List<SlotView> getAvailableSlots() { return availableSlots; }
}

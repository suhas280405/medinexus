package com.mediway.backend.scheduling;

import com.mediway.backend.scheduling.AppointmentDtos.AppointmentResponse;
import com.mediway.backend.scheduling.AppointmentDtos.BookAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.DoctorAvailabilityResponse;
import com.mediway.backend.scheduling.AppointmentDtos.DoctorDaySlotsResponse;
import com.mediway.backend.scheduling.AppointmentDtos.RescheduleAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateAppointmentStatusRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateDoctorAvailabilityRequest;
import com.mediway.backend.security.AccessPolicy;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AppointmentController {
    private final AppointmentService service;
    private final DoctorAvailabilityService availability;
    private final AccessPolicy access;

    public AppointmentController(
            AppointmentService service,
            DoctorAvailabilityService availability,
            AccessPolicy access) {
        this.service = service;
        this.availability = availability;
        this.access = access;
    }

    @GetMapping({"/appointments", "/appointments/my", "/admin/appointments", "/api/v1/appointments", "/api/v1/admin/appointments"})
    public List<AppointmentResponse> list(Authentication auth) {
        return service.listForCaller(access.caller(auth));
    }

    @GetMapping("/api/v1/appointments/paged")
    public Page<AppointmentResponse> listPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return service.listPagedForCaller(access.caller(auth), PageRequest.of(Math.max(page, 0), clampedSize));
    }

    @GetMapping({"/doctors/{id}/appointments", "/api/v1/doctors/{id}/appointments"})
    public List<AppointmentResponse> doctor(@PathVariable Long id, Authentication auth) {
        return service.listForDoctor(access.caller(auth), id);
    }

    @GetMapping({"/appointments/{id}", "/api/v1/appointments/{id}"})
    public AppointmentResponse one(@PathVariable Long id, Authentication auth) {
        return service.getOne(access.caller(auth), id);
    }

    @GetMapping({"/appointments/slots", "/api/v1/appointments/slots"})
    public DoctorDaySlotsResponse availableSlots(
            @RequestParam Long doctorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return availability.getDaySlots(doctorId, date);
    }

    @GetMapping({"/doctors/{id}/slots", "/api/v1/doctors/{id}/slots"})
    public DoctorDaySlotsResponse doctorSlots(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return availability.getDaySlots(id, date);
    }

    @GetMapping({"/doctors/{id}/availability", "/api/v1/doctors/{id}/availability"})
    public DoctorAvailabilityResponse doctorAvailability(@PathVariable Long id) {
        return availability.getSchedule(id);
    }

    @PutMapping({"/doctors/{id}/availability", "/api/v1/doctors/{id}/availability"})
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public DoctorAvailabilityResponse updateDoctorAvailability(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDoctorAvailabilityRequest request,
            Authentication auth) {
        return availability.updateSchedule(access.caller(auth), id, request);
    }

    @PostMapping({"/appointments", "/api/v1/appointments"})
    @PreAuthorize("hasRole('PATIENT')")
    public AppointmentResponse book(
            @Valid @RequestBody BookAppointmentRequest booking,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication auth) {
        return service.book(access.caller(auth), booking, idempotencyKey);
    }

    @PutMapping({"/appointments/{id}/reschedule", "/api/v1/appointments/{id}/reschedule"})
    public AppointmentResponse reschedule(
            @PathVariable Long id,
            @Valid @RequestBody RescheduleAppointmentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication auth) {
        return service.reschedule(access.caller(auth), id, request, idempotencyKey);
    }

    @PutMapping({"/appointments/{id}/status", "/admin/appointments/{id}/status", "/api/v1/appointments/{id}/status", "/api/v1/admin/appointments/{id}/status"})
    public AppointmentResponse status(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAppointmentStatusRequest update,
            Authentication auth) {
        return service.updateStatus(access.caller(auth), id, update);
    }

    @DeleteMapping({"/appointments/{id}", "/api/v1/appointments/{id}"})
    public AppointmentResponse cancel(@PathVariable Long id, Authentication auth) {
        return service.cancel(access.caller(auth), id);
    }
}

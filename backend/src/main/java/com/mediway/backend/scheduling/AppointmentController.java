package com.mediway.backend.scheduling;

import com.mediway.backend.scheduling.AppointmentDtos.AppointmentResponse;
import com.mediway.backend.scheduling.AppointmentDtos.BookAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateAppointmentStatusRequest;
import com.mediway.backend.security.AccessPolicy;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AppointmentController {
    private final AppointmentService service;
    private final AccessPolicy access;

    public AppointmentController(AppointmentService service, AccessPolicy access) {
        this.service = service;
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

    @PostMapping({"/appointments", "/api/v1/appointments"})
    @PreAuthorize("hasRole('PATIENT')")
    public AppointmentResponse book(@Valid @RequestBody BookAppointmentRequest booking, Authentication auth) {
        return service.book(access.caller(auth), booking);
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

package com.mediway.backend.clinical;

import com.mediway.backend.clinical.MedicalRecordDtos.ClinicalRecordRequest;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordMutationResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordRevisionResponse;
import com.mediway.backend.security.AccessPolicy;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/medical-records", "/api/medical-records", "/api/v1/medical-records"})
public class MedicalRecordController {
    private final MedicalRecordService service;
    private final AccessPolicy access;

    public MedicalRecordController(MedicalRecordService service, AccessPolicy access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping({"", "/all"})
    public List<MedicalRecordResponse> list(Authentication auth) {
        return service.listForCaller(access.caller(auth));
    }

    @GetMapping("/paged")
    public Page<MedicalRecordResponse> listPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return service.listPagedForCaller(access.caller(auth), PageRequest.of(Math.max(page, 0), clampedSize));
    }

    @GetMapping("/patient/{id}")
    public List<MedicalRecordResponse> patient(@PathVariable Long id, Authentication auth) {
        return service.listForPatient(access.caller(auth), id);
    }

    @GetMapping("/doctor/{id}")
    public List<MedicalRecordResponse> doctor(@PathVariable Long id, Authentication auth) {
        return service.listForDoctor(access.caller(auth), id);
    }

    @GetMapping("/appointment/{appointmentId}")
    public List<MedicalRecordResponse> appointment(@PathVariable Long appointmentId, Authentication auth) {
        return service.listForAppointment(access.caller(auth), appointmentId);
    }

    @GetMapping("/{id}")
    public MedicalRecordResponse one(@PathVariable Long id, Authentication auth) {
        return service.getOne(access.caller(auth), id);
    }

    @GetMapping("/{id}/history")
    public List<MedicalRecordRevisionResponse> history(@PathVariable Long id, Authentication auth) {
        return service.getHistory(access.caller(auth), id);
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    public MedicalRecordMutationResponse create(
            @Valid @RequestBody ClinicalRecordRequest input,
            Authentication auth) {
        return service.create(access.caller(auth), input);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('DOCTOR')")
    public MedicalRecordMutationResponse update(
            @PathVariable Long id,
            @Valid @RequestBody ClinicalRecordRequest input,
            Authentication auth) {
        return service.update(access.caller(auth), id, input);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('DOCTOR')")
    public Map<String, Boolean> delete(@PathVariable Long id, Authentication auth) {
        service.delete(access.caller(auth), id);
        return Map.of("success", true);
    }
}

package com.mediway.backend.identity;

import com.mediway.backend.identity.IdentityDtos.AccountSummaryResponse;
import com.mediway.backend.identity.IdentityDtos.DoctorSummaryResponse;
import com.mediway.backend.identity.IdentityDtos.PatientProfileResponse;
import com.mediway.backend.identity.IdentityDtos.ProvisionAccountRequest;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PeopleController {
    private final IdentityDirectoryService directory;
    private final AccessPolicy access;

    public PeopleController(IdentityDirectoryService directory, AccessPolicy access) {
        this.directory = directory;
        this.access = access;
    }

    @GetMapping({"/doctors", "/appointments/doctors", "/admin/doctors", "/api/v1/doctors", "/api/v1/admin/doctors"})
    public List<DoctorSummaryResponse> doctors(Authentication auth) {
        return directory.listDoctors(isAdmin(auth));
    }

    @GetMapping({"/doctors/{id}", "/appointments/doctors/{id}", "/admin/doctors/{id}", "/api/v1/doctors/{id}", "/api/v1/admin/doctors/{id}"})
    public DoctorSummaryResponse doctor(@PathVariable Long id, Authentication auth) {
        return directory.getDoctor(id, isAdmin(auth));
    }

    @GetMapping({"/patients", "/api/v1/patients"})
    public List<PatientProfileResponse> patients(Authentication auth) {
        return directory.listPatients(access.caller(auth));
    }

    @GetMapping("/api/v1/patients/paged")
    public Page<PatientProfileResponse> patientsPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return directory.listPatientsPaged(access.caller(auth), PageRequest.of(Math.max(page, 0), clampedSize));
    }

    @GetMapping({"/patients/{id}", "/api/patients/{id}", "/api/v1/patients/{id}"})
    public PatientProfileResponse patient(@PathVariable Long id, Authentication auth) {
        return directory.getPatient(access.caller(auth), id);
    }

    @GetMapping({"/api/patients/batch", "/api/v1/patients/batch"})
    public List<PatientProfileResponse> batch(@RequestParam List<Long> ids, Authentication auth) {
        return directory.getPatientsBatch(access.caller(auth), ids);
    }

    @GetMapping({"/admin/users", "/api/v1/admin/users"})
    @PreAuthorize("hasRole('ADMIN')")
    public List<AccountSummaryResponse> users() {
        return directory.listAllAccounts();
    }

    @GetMapping("/api/v1/admin/users/paged")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<AccountSummaryResponse> usersPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return directory.listAllAccountsPaged(PageRequest.of(Math.max(page, 0), clampedSize));
    }

    @PostMapping({"/admin/users", "/api/v1/admin/users"})
    @PreAuthorize("hasRole('ADMIN')")
    public AccountSummaryResponse provision(@Valid @RequestBody ProvisionAccountRequest input) {
        return directory.provisionAccount(input);
    }

    @PostMapping({"/admin/doctors", "/api/v1/admin/doctors"})
    @PreAuthorize("hasRole('ADMIN')")
    public DoctorSummaryResponse provisionDoctor(@Valid @RequestBody ProvisionAccountRequest input) {
        return directory.provisionDoctor(input);
    }

    @DeleteMapping({"/admin/users/{id}", "/api/v1/admin/users/{id}"})
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Boolean> disable(@PathVariable Long id, Authentication auth) {
        directory.disableAccount(access.caller(auth), id);
        return Map.of("success", true);
    }

    @DeleteMapping({"/admin/doctors/{id}", "/api/v1/admin/doctors/{id}"})
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Boolean> disableDoctor(@PathVariable Long id) {
        directory.disableDoctor(id);
        return Map.of("success", true);
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getPrincipal() instanceof AccountPrincipal p && access.admin(p);
    }
}

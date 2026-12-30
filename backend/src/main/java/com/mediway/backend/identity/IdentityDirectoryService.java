package com.mediway.backend.identity;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.User;
import com.mediway.backend.identity.IdentityDtos.AccountSummaryResponse;
import com.mediway.backend.identity.IdentityDtos.DoctorSummaryResponse;
import com.mediway.backend.identity.IdentityDtos.PatientProfileResponse;
import com.mediway.backend.identity.IdentityDtos.ProvisionAccountRequest;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.security.AccessPolicy;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class IdentityDirectoryService {
    private final AccountService accountService;
    private final AccountRepository identities;
    private final DoctorRepository doctors;
    private final UserRepository patients;
    private final AccessPolicy access;

    public IdentityDirectoryService(
            AccountService accountService,
            AccountRepository identities,
            DoctorRepository doctors,
            UserRepository patients,
            AccessPolicy access) {
        this.accountService = accountService;
        this.identities = identities;
        this.doctors = doctors;
        this.patients = patients;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<DoctorSummaryResponse> listDoctors(boolean includeDisabled) {
        List<Account> doctorAccounts = includeDisabled
                ? identities.findByRoleOrderByIdAsc(Account.Role.DOCTOR)
                : identities.findByRoleAndEnabledTrueOrderByIdAsc(Account.Role.DOCTOR);
        List<Long> ids = doctorAccounts.stream()
                .map(Account::getProfileId)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        return doctors.findAllById(ids).stream()
                .map(DoctorSummaryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DoctorSummaryResponse getDoctor(Long doctorId, boolean includeDisabled) {
        boolean allowed = includeDisabled
                ? identities.findByRoleAndProfileId(Account.Role.DOCTOR, doctorId).isPresent()
                : identities.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, doctorId);
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Doctor doctor = doctors.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return DoctorSummaryResponse.from(doctor);
    }

    @Transactional(readOnly = true)
    public List<PatientProfileResponse> listPatients(AccountPrincipal caller) {
        if (access.admin(caller)) {
            return patients.findAll().stream().map(PatientProfileResponse::from).toList();
        }
        if (caller.role() == Account.Role.PATIENT) {
            return patients.findById(caller.profileId()).map(PatientProfileResponse::from).stream().toList();
        }
        if (caller.role() == Account.Role.DOCTOR) {
            return patients.findPatientsTreatedByDoctor(caller.profileId(), Appointment.Status.CANCELLED)
                    .stream().map(PatientProfileResponse::from).toList();
        }
        return List.of();
    }

    @Transactional(readOnly = true)
    public Page<PatientProfileResponse> listPatientsPaged(AccountPrincipal caller, Pageable pageable) {
        if (access.admin(caller)) {
            return patients.findAll(pageable).map(PatientProfileResponse::from);
        }
        if (caller.role() == Account.Role.PATIENT) {
            List<PatientProfileResponse> own = pageable.getOffset() == 0 ? listPatients(caller) : List.of();
            return new org.springframework.data.domain.PageImpl<>(own, pageable, 1);
        }
        if (caller.role() == Account.Role.DOCTOR) {
            return patients.findPatientsTreatedByDoctor(caller.profileId(), Appointment.Status.CANCELLED, pageable)
                    .map(PatientProfileResponse::from);
        }
        throw new org.springframework.security.access.AccessDeniedException("Access denied");
    }

    @Transactional(readOnly = true)
    public PatientProfileResponse getPatient(AccountPrincipal caller, Long patientId) {
        access.patient(caller, patientId);
        User user = patients.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return PatientProfileResponse.from(user);
    }

    @Transactional(readOnly = true)
    public List<PatientProfileResponse> getPatientsBatch(AccountPrincipal caller, List<Long> ids) {
        ids.forEach(id -> access.patient(caller, id));
        return patients.findAllById(ids).stream().map(PatientProfileResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AccountSummaryResponse> listAllAccounts() {
        return identities.findAll().stream().map(AccountSummaryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Page<AccountSummaryResponse> listAllAccountsPaged(Pageable pageable) {
        return identities.findAllByOrderByIdAsc(pageable).map(AccountSummaryResponse::from);
    }

    @Transactional
    public AccountSummaryResponse provisionAccount(ProvisionAccountRequest input) {
        if (input.role() == null) {
            throw new IllegalArgumentException("Role is required");
        }
        String resolvedName = input.name() != null ? input.name() : input.fullName();
        return AccountSummaryResponse.from(
                accountService.provision(resolvedName, input.email(), input.password(), input.role(), input.specialization()));
    }

    @Transactional
    public DoctorSummaryResponse provisionDoctor(ProvisionAccountRequest input) {
        String resolvedName = input.name() != null ? input.name() : input.fullName();
        Account account = accountService.provision(
                resolvedName, input.email(), input.password(), Account.Role.DOCTOR, input.specialization());
        Doctor doctor = doctors.findById(account.getProfileId()).orElseThrow();
        return DoctorSummaryResponse.from(doctor);
    }

    @Transactional
    public void disableAccount(AccountPrincipal caller, Long accountId) {
        access.require(!accountId.equals(caller.accountId()));
        Account account = identities.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        account.disable();
        identities.save(account);
        if (account.getRole() == Account.Role.DOCTOR && account.getProfileId() != null) {
            doctors.findById(account.getProfileId()).ifPresent(doctor -> {
                doctor.setAvailable(false);
                doctors.save(doctor);
            });
        }
    }

    @Transactional
    public void disableDoctor(Long doctorId) {
        Account account = identities.findByRoleAndProfileId(Account.Role.DOCTOR, doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        account.disable();
        identities.save(account);
        Doctor doctor = doctors.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        doctor.setAvailable(false);
        doctors.save(doctor);
    }
}

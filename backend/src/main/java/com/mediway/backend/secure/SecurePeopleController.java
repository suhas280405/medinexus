package com.mediway.backend.secure;

import com.mediway.backend.account.*;
import com.mediway.backend.entity.*;
import com.mediway.backend.repository.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
public class SecurePeopleController {
    private final AccountService accounts; private final AccountRepository identities;
    private final DoctorRepository doctors; private final UserRepository patients; private final AccessPolicy access;
    public SecurePeopleController(AccountService accounts, AccountRepository identities, DoctorRepository doctors, UserRepository patients,AccessPolicy access) {
        this.accounts=accounts;this.identities=identities;this.doctors=doctors;this.patients=patients;this.access=access;
    }
    @GetMapping({"/doctors","/appointments/doctors","/admin/doctors"}) public List<Map<String,Object>> doctors(Authentication auth) {
        boolean admin=auth!=null && auth.getPrincipal() instanceof AccountPrincipal p && access.admin(p);
        var ids=identities.findAll().stream().filter(a -> a.getRole()==Account.Role.DOCTOR && (admin || a.isEnabled())).map(Account::getProfileId).toList();
        return doctors.findAllById(ids).stream().map(this::directory).toList();
    }
    @GetMapping({"/doctors/{id}","/appointments/doctors/{id}","/admin/doctors/{id}"})
    public Map<String,Object> doctor(@PathVariable Long id,Authentication auth) {
        boolean admin=auth!=null && auth.getPrincipal() instanceof AccountPrincipal p && access.admin(p);
        if(identities.findAll().stream().noneMatch(a -> a.getRole()==Account.Role.DOCTOR && id.equals(a.getProfileId()) && (admin || a.isEnabled()))) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return directory(doctors.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));}
    @GetMapping("/patients") public List<User> patients(Authentication auth) {
        var p=access.caller(auth);
        return patients.findAll().stream().filter(u -> access.admin(p) || (p.role()==Account.Role.PATIENT && u.getId().equals(p.profileId())) || access.treats(p,u.getId())).toList();
    }
    @GetMapping({"/patients/{id}","/api/patients/{id}"}) public User patient(@PathVariable Long id,Authentication auth) {
        access.patient(access.caller(auth),id);return patients.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    @GetMapping("/api/patients/batch") public List<User> batch(@RequestParam List<Long> ids,Authentication auth) {
        var p=access.caller(auth);ids.forEach(id -> access.patient(p,id));return patients.findAllById(ids);
    }
    @GetMapping("/admin/users") @PreAuthorize("hasRole('ADMIN')") public List<Map<String,Object>> users() {return identities.findAll().stream().map(this::accountView).toList();}
    public record Provision(String name,String fullName,String email,String password,Account.Role role,String specialization) {}
    @PostMapping("/admin/users") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> provision(@RequestBody Provision input) {
        if (input.role()==null) throw new IllegalArgumentException("Role is required");
        return accountView(accounts.provision(input.name()!=null?input.name():input.fullName(),input.email(),input.password(),input.role(),input.specialization()));
    }
    @PostMapping("/admin/doctors") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> provisionDoctor(@RequestBody Provision input) {
        Account account=accounts.provision(input.name()!=null?input.name():input.fullName(),input.email(),input.password(),Account.Role.DOCTOR,input.specialization());
        return directory(doctors.findById(account.getProfileId()).orElseThrow());
    }
    @DeleteMapping("/admin/users/{id}") @PreAuthorize("hasRole('ADMIN')") @Transactional
    public Map<String,Boolean> disable(@PathVariable Long id,Authentication auth) {
        access.require(!id.equals(access.caller(auth).accountId()));
        Account account=identities.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));account.disable();identities.save(account);
        if (account.getRole()==Account.Role.DOCTOR) doctors.findById(account.getProfileId()).ifPresent(d -> {d.setAvailable(false);doctors.save(d);});
        return Map.of("success",true);
    }
    @DeleteMapping("/admin/doctors/{id}") @PreAuthorize("hasRole('ADMIN')") @Transactional
    public Map<String,Boolean> disableDoctor(@PathVariable Long id) {
        Account account=identities.findAll().stream().filter(a -> a.getRole()==Account.Role.DOCTOR && id.equals(a.getProfileId())).findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        account.disable();identities.save(account);Doctor doctor=doctors.findById(id).orElseThrow();doctor.setAvailable(false);doctors.save(doctor);return Map.of("success",true);
    }
    private Map<String,Object> accountView(Account a) {
        Map<String,Object> result=new HashMap<>();result.put("id",a.getId());result.put("accountId",a.getId());result.put("profileId",a.getProfileId());result.put("name",a.getName());result.put("email",a.getEmail());result.put("role",a.getRole());result.put("enabled",a.isEnabled());return result;
    }
    private Map<String,Object> directory(Doctor d) {
        Map<String,Object> result=new HashMap<>();result.put("id",d.getId());result.put("doctorId",d.getId());result.put("name",d.getName());result.put("specialization",d.getSpecialization());result.put("available",d.getAvailable());result.put("consultationFee",500);return result;
    }
}

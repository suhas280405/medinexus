package com.mediway.backend.secure;

import com.mediway.backend.account.*;
import com.mediway.backend.entity.*;
import com.mediway.backend.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class AccessPolicy {
    private final AppointmentRepository appointments;
    public AccessPolicy(AppointmentRepository appointments) { this.appointments = appointments; }
    public AccountPrincipal caller(Authentication authentication) { return (AccountPrincipal)authentication.getPrincipal(); }
    public boolean admin(AccountPrincipal p) { return p.role() == Account.Role.ADMIN; }
    public void require(boolean condition) { if (!condition) throw new AccessDeniedException("Access denied"); }
    public boolean treats(AccountPrincipal p, Long patientId) {
        return p.role() == Account.Role.DOCTOR && appointments.existsByDoctorIdAndPatientIdAndStatusNot(p.profileId(), patientId, Appointment.Status.CANCELLED);
    }
    public void patient(AccountPrincipal p, Long patientId) {
        require(admin(p) || (p.role()==Account.Role.PATIENT && patientId.equals(p.profileId())) || treats(p,patientId));
    }
    public Appointment appointment(AccountPrincipal p, Long id) {
        Appointment appointment = appointments.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        require(admin(p) || (p.role()==Account.Role.PATIENT && appointment.getPatientId().equals(p.profileId()))
            || (p.role()==Account.Role.DOCTOR && appointment.getDoctorId().equals(p.profileId())));
        return appointment;
    }
}

package com.mediway.backend.security;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.AppointmentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccessPolicy {
    private final AppointmentRepository appointments;

    public AccessPolicy(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    public AccountPrincipal caller(Authentication authentication) {
        return (AccountPrincipal) authentication.getPrincipal();
    }

    public boolean admin(AccountPrincipal principal) {
        return principal.role() == Account.Role.ADMIN;
    }

    public void require(boolean condition) {
        if (!condition) {
            throw new AccessDeniedException("Access denied");
        }
    }

    public boolean treats(AccountPrincipal principal, Long patientId) {
        return principal.role() == Account.Role.DOCTOR
                && appointments.existsByDoctorIdAndPatientIdAndStatusNot(
                        principal.profileId(), patientId, Appointment.Status.CANCELLED);
    }

    public void patient(AccountPrincipal principal, Long patientId) {
        require(admin(principal)
                || (principal.role() == Account.Role.PATIENT && patientId.equals(principal.profileId()))
                || treats(principal, patientId));
    }

    public Appointment appointment(AccountPrincipal principal, Long id) {
        Appointment appointment = appointments.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireAppointment(principal, appointment);
        return appointment;
    }

    public void requireAppointment(AccountPrincipal principal, Appointment appointment) {
        require(admin(principal)
                || (principal.role() == Account.Role.PATIENT && appointment.getPatientId().equals(principal.profileId()))
                || (principal.role() == Account.Role.DOCTOR && appointment.getDoctorId().equals(principal.profileId())));
    }

    public Appointment appointmentForUpdate(AccountPrincipal principal, Long id) {
        Appointment appointment = appointments.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireAppointment(principal, appointment);
        return appointment;
    }
}

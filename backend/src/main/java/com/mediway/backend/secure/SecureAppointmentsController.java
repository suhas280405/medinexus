package com.mediway.backend.secure;

import com.mediway.backend.account.*;
import com.mediway.backend.entity.*;
import com.mediway.backend.repository.*;
import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

@RestController
public class SecureAppointmentsController {
    private final AppointmentRepository appointments;
    private final DoctorRepository doctors;
    private final UserRepository patients;
    private final PaymentRepository payments;
    private final AccessPolicy access;
    private final AccountRepository accounts;
    public SecureAppointmentsController(AppointmentRepository appointments, DoctorRepository doctors, UserRepository patients, PaymentRepository payments, AccessPolicy access, AccountRepository accounts) {
        this.accounts=accounts; this.appointments=appointments; this.doctors=doctors; this.patients=patients; this.payments=payments; this.access=access;
    }
    @GetMapping({"/appointments","/appointments/my","/admin/appointments"})
    public List<Map<String,Object>> list(Authentication auth) {
        var p=access.caller(auth);
        List<Appointment> results = access.admin(p) ? appointments.findAll() : p.role()==Account.Role.DOCTOR
            ? appointments.findByDoctorIdOrderByAppointmentDateDesc(p.profileId()) : appointments.findByPatientIdOrderByAppointmentDateDesc(p.profileId());
        return results.stream().map(this::view).toList();
    }
    @GetMapping("/doctors/{id}/appointments") public List<Map<String,Object>> doctor(@PathVariable Long id, Authentication auth) {
        var p=access.caller(auth); access.require(access.admin(p) || (p.role()==Account.Role.DOCTOR && id.equals(p.profileId())));
        return appointments.findByDoctorIdOrderByAppointmentDateDesc(id).stream().map(this::view).toList();
    }
    @GetMapping("/appointments/{id}") public Map<String,Object> one(@PathVariable Long id,Authentication auth) { return view(access.appointment(access.caller(auth),id)); }
    public record Booking(@NotNull Long doctorId,@NotBlank String appointmentDate,@NotBlank String appointmentTime,@Size(max=1000) String reason) {}
    @PostMapping("/appointments") @PreAuthorize("hasRole('PATIENT')")
    public Map<String,Object> book(@Valid @RequestBody Booking booking,Authentication auth) {
        Doctor doctor=doctors.findById(booking.doctorId()).orElseThrow(() -> new IllegalArgumentException("Doctor does not exist"));
        if (accounts.findAll().stream().noneMatch(a -> a.getRole()==Account.Role.DOCTOR && a.isEnabled() && doctor.getId().equals(a.getProfileId()))) throw new IllegalArgumentException("Doctor unavailable");
        if (!Boolean.TRUE.equals(doctor.getAvailable())) throw new IllegalArgumentException("Doctor unavailable");
        LocalDateTime when=LocalDateTime.of(LocalDate.parse(booking.appointmentDate()), LocalTime.parse(booking.appointmentTime()));
        if (!when.isAfter(LocalDateTime.now())) throw new IllegalArgumentException("Appointment must be in the future");
        return view(appointments.save(new Appointment(access.caller(auth).profileId(),doctor.getId(),when,booking.reason())));
    }
    public record Status(@NotNull Appointment.Status status) {}
    @PutMapping({"/appointments/{id}/status","/admin/appointments/{id}/status"}) @Transactional
    public Map<String,Object> status(@PathVariable Long id,@Valid @RequestBody Status update,Authentication auth) {
        var p=access.caller(auth); Appointment appointment=access.appointment(p,id);
        access.require(p.role()!=Account.Role.PATIENT || update.status()==Appointment.Status.CANCELLED);
        appointment.setStatus(update.status()); return view(appointments.save(appointment));
    }
    @DeleteMapping("/appointments/{id}") @Transactional public Map<String,Object> cancel(@PathVariable Long id,Authentication auth) {
        Appointment appointment=access.appointment(access.caller(auth),id); appointment.setStatus(Appointment.Status.CANCELLED);
        return view(appointments.save(appointment));
    }
    private Map<String,Object> view(Appointment a) {
        Map<String,Object> m=new HashMap<>(); m.put("id",a.getId());m.put("appointmentId",a.getId());m.put("patientId",a.getPatientId());m.put("doctorId",a.getDoctorId());
        m.put("appointmentDate",a.getAppointmentDate());m.put("date",a.getAppointmentDate().toLocalDate());m.put("time",a.getAppointmentDate().toLocalTime());
        m.put("status",a.getStatus());m.put("notes",a.getNotes());m.put("reason",a.getNotes());m.put("consultationFee",500);
        doctors.findById(a.getDoctorId()).ifPresent(d -> {m.put("doctorName",d.getName());m.put("doctorSpecialization",d.getSpecialization());});
        patients.findById(a.getPatientId()).ifPresent(u -> {m.put("patientName",u.getName());m.put("patientEmail",u.getEmail());m.put("patientPhone",u.getPhone());});
        boolean paid=payments.findByAppointmentIdOrderByPaymentDateDesc(a.getId()).stream().anyMatch(p -> p.getStatus()==Payment.Status.COMPLETED);
        m.put("isPaid",paid);m.put("paymentStatus",paid?"COMPLETED":"PENDING");return m;
    }
}

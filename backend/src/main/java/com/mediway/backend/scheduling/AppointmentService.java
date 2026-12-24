package com.mediway.backend.scheduling;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.entity.User;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.scheduling.AppointmentDtos.AppointmentResponse;
import com.mediway.backend.scheduling.AppointmentDtos.BookAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateAppointmentStatusRequest;
import com.mediway.backend.security.AccessPolicy;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentService {
    private static final int CONSULTATION_FEE = 500;

    private final AppointmentRepository appointments;
    private final DoctorRepository doctors;
    private final UserRepository patients;
    private final PaymentRepository payments;
    private final AccountRepository accounts;
    private final AccessPolicy access;

    public AppointmentService(
            AppointmentRepository appointments,
            DoctorRepository doctors,
            UserRepository patients,
            PaymentRepository payments,
            AccountRepository accounts,
            AccessPolicy access) {
        this.appointments = appointments;
        this.doctors = doctors;
        this.patients = patients;
        this.payments = payments;
        this.accounts = accounts;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> listForCaller(AccountPrincipal caller) {
        List<Appointment> results = access.admin(caller)
                ? appointments.findAll()
                : caller.role() == Account.Role.DOCTOR
                        ? appointments.findByDoctorIdOrderByAppointmentDateDesc(caller.profileId())
                        : appointments.findByPatientIdOrderByAppointmentDateDesc(caller.profileId());
        return toResponses(results);
    }

    @Transactional(readOnly = true)
    public Page<AppointmentResponse> listPagedForCaller(AccountPrincipal caller, Pageable pageable) {
        Page<Appointment> page = access.admin(caller)
                ? appointments.findAllByOrderByAppointmentDateDesc(pageable)
                : caller.role() == Account.Role.DOCTOR
                        ? appointments.findByDoctorIdOrderByAppointmentDateDesc(caller.profileId(), pageable)
                        : appointments.findByPatientIdOrderByAppointmentDateDesc(caller.profileId(), pageable);
        List<AppointmentResponse> enriched = toResponses(page.getContent());
        Map<Long, AppointmentResponse> byId = enriched.stream()
                .collect(Collectors.toMap(AppointmentResponse::id, Function.identity()));
        return page.map(a -> byId.get(a.getId()));
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> listForDoctor(AccountPrincipal caller, Long doctorId) {
        access.require(access.admin(caller)
                || (caller.role() == Account.Role.DOCTOR && doctorId.equals(caller.profileId())));
        return toResponses(appointments.findByDoctorIdOrderByAppointmentDateDesc(doctorId));
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getOne(AccountPrincipal caller, Long appointmentId) {
        return toResponse(access.appointment(caller, appointmentId));
    }

    @Transactional
    public AppointmentResponse book(AccountPrincipal caller, BookAppointmentRequest booking) {
        Doctor doctor = doctors.findById(booking.doctorId())
                .orElseThrow(() -> new IllegalArgumentException("Doctor does not exist"));
        if (!accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, doctor.getId())) {
            throw new IllegalArgumentException("Doctor unavailable");
        }
        if (!Boolean.TRUE.equals(doctor.getAvailable())) {
            throw new IllegalArgumentException("Doctor unavailable");
        }
        LocalDateTime when = LocalDateTime.of(
                LocalDate.parse(booking.appointmentDate()),
                LocalTime.parse(booking.appointmentTime()));
        if (!when.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Appointment must be in the future");
        }
        Appointment saved = appointments.save(
                new Appointment(caller.profileId(), doctor.getId(), when, booking.reason()));
        return toResponse(saved);
    }

    @Transactional
    public AppointmentResponse updateStatus(
            AccountPrincipal caller, Long appointmentId, UpdateAppointmentStatusRequest update) {
        Appointment appointment = access.appointment(caller, appointmentId);
        access.require(caller.role() != Account.Role.PATIENT
                || update.status() == Appointment.Status.CANCELLED);
        appointment.setStatus(update.status());
        if (update.status() == Appointment.Status.CANCELLED && update.reason() != null && !update.reason().isBlank()) {
            appointment.setNotes(update.reason().trim());
        }
        return toResponse(appointments.save(appointment));
    }

    @Transactional
    public AppointmentResponse cancel(AccountPrincipal caller, Long appointmentId) {
        Appointment appointment = access.appointment(caller, appointmentId);
        appointment.setStatus(Appointment.Status.CANCELLED);
        return toResponse(appointments.save(appointment));
    }

    private AppointmentResponse toResponse(Appointment a) {
        return toResponses(List.of(a)).get(0);
    }

    private List<AppointmentResponse> toResponses(List<Appointment> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> doctorIds = list.stream().map(Appointment::getDoctorId).collect(Collectors.toSet());
        Set<Long> patientIds = list.stream().map(Appointment::getPatientId).collect(Collectors.toSet());
        List<Long> appointmentIds = list.stream().map(Appointment::getId).toList();

        Map<Long, Doctor> doctorMap = doctors.findAllById(doctorIds).stream()
                .collect(Collectors.toMap(Doctor::getId, Function.identity()));
        Map<Long, User> patientMap = patients.findAllById(patientIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Set<Long> paidAppointmentIds = payments.findByAppointmentIdInAndStatus(appointmentIds, Payment.Status.COMPLETED)
                .stream()
                .map(Payment::getAppointmentId)
                .collect(Collectors.toSet());

        return list.stream().map(a -> {
            Doctor doc = doctorMap.get(a.getDoctorId());
            User pat = patientMap.get(a.getPatientId());
            boolean paid = paidAppointmentIds.contains(a.getId());
            return new AppointmentResponse(
                    a.getId(),
                    a.getId(),
                    a.getPatientId(),
                    a.getDoctorId(),
                    a.getAppointmentDate(),
                    a.getAppointmentDate().toLocalDate(),
                    a.getAppointmentDate().toLocalTime(),
                    a.getStatus(),
                    a.getNotes(),
                    a.getNotes(),
                    CONSULTATION_FEE,
                    doc != null ? doc.getName() : null,
                    doc != null ? doc.getSpecialization() : null,
                    pat != null ? pat.getName() : null,
                    pat != null ? pat.getEmail() : null,
                    pat != null ? pat.getPhone() : null,
                    paid,
                    paid ? "COMPLETED" : "PENDING");
        }).toList();
    }
}

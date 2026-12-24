package com.mediway.backend.scheduling;

import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.scheduling.AppointmentDtos.AvailabilityRuleDto;
import com.mediway.backend.scheduling.AppointmentDtos.BookAppointmentRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateAppointmentStatusRequest;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateDoctorAvailabilityRequest;
import com.mediway.backend.security.AccessPolicy;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class Phase4SchedulingUnitTest {
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2030-01-07T09:00:00Z"), ZoneOffset.UTC); // Monday 09:00 UTC

    private static Doctor activeDoctor(Long id) {
        Doctor doctor = new Doctor();
        doctor.setId(id);
        doctor.setName("Dr. Patel");
        doctor.setSpecialization("Cardiology");
        doctor.setAvailable(true);
        return doctor;
    }

    @Test
    void availabilityRejectsDuplicateDaysInvalidTimesAndUnauthorizedEditors() {
        DoctorRepository doctors = mock(DoctorRepository.class);
        AccountRepository accounts = mock(AccountRepository.class);
        DoctorAvailabilityRepository availabilities = mock(DoctorAvailabilityRepository.class);
        AppointmentSlotRepository slots = mock(AppointmentSlotRepository.class);
        AccessPolicy access = new AccessPolicy(mock(AppointmentRepository.class));

        DoctorAvailabilityService service = new DoctorAvailabilityService(
                doctors, accounts, availabilities, slots, access, FIXED_CLOCK);

        when(doctors.existsById(10L)).thenReturn(true);
        when(accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, 10L)).thenReturn(true);

        AccountPrincipal otherDoctor = new AccountPrincipal(2L, "other@example.org", "h", Account.Role.DOCTOR, 99L);
        assertThrows(AccessDeniedException.class, () -> service.updateSchedule(
                otherDoctor, 10L,
                new UpdateDoctorAvailabilityRequest(List.of(
                        new AvailabilityRuleDto(DayOfWeek.MONDAY, true, LocalTime.of(9, 0), LocalTime.of(12, 0), 30)))));

        AccountPrincipal ownerDoctor = new AccountPrincipal(1L, "doc@example.org", "h", Account.Role.DOCTOR, 10L);
        assertThrows(IllegalArgumentException.class, () -> service.updateSchedule(
                ownerDoctor, 10L,
                new UpdateDoctorAvailabilityRequest(List.of(
                        new AvailabilityRuleDto(DayOfWeek.MONDAY, true, LocalTime.of(9, 0), LocalTime.of(12, 0), 30),
                        new AvailabilityRuleDto(DayOfWeek.MONDAY, true, LocalTime.of(13, 0), LocalTime.of(15, 0), 30)))));

        assertThrows(IllegalArgumentException.class, () -> service.updateSchedule(
                ownerDoctor, 10L,
                new UpdateDoctorAvailabilityRequest(List.of(
                        new AvailabilityRuleDto(DayOfWeek.TUESDAY, true, LocalTime.of(12, 0), LocalTime.of(9, 0), 30)))));

        assertThrows(IllegalArgumentException.class, () -> service.updateSchedule(
                ownerDoctor, 10L,
                new UpdateDoctorAvailabilityRequest(List.of(
                        new AvailabilityRuleDto(DayOfWeek.WEDNESDAY, true, LocalTime.of(9, 0), LocalTime.of(12, 0), 25)))));
    }

    @Test
    void validationRejectsPastInactiveDayAndMisalignedSlots() {
        DoctorRepository doctors = mock(DoctorRepository.class);
        AccountRepository accounts = mock(AccountRepository.class);
        DoctorAvailabilityRepository availabilities = mock(DoctorAvailabilityRepository.class);
        AppointmentSlotRepository slots = mock(AppointmentSlotRepository.class);
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        UserRepository patients = mock(UserRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        BookingIdempotencyRepository idempotency = mock(BookingIdempotencyRepository.class);
        AccessPolicy access = new AccessPolicy(appointments);

        DoctorAvailabilityService availabilityService = new DoctorAvailabilityService(
                doctors, accounts, availabilities, slots, access, FIXED_CLOCK);
        AppointmentService appointmentService = new AppointmentService(
                appointments, doctors, patients, payments, accounts, access,
                availabilityService, slots, idempotency);

        Doctor doc = activeDoctor(20L);
        when(doctors.findByIdForUpdate(20L)).thenReturn(Optional.of(doc));
        when(accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, 20L)).thenReturn(true);
        when(availabilities.findByDoctorIdOrderByDayOfWeekAsc(20L)).thenReturn(List.of());

        AccountPrincipal patient = new AccountPrincipal(5L, "pat@example.org", "h", Account.Role.PATIENT, 10L);

        // Past/current slot at 2030-01-07 09:00 UTC (FIXED_CLOCK == 09:00)
        assertThrows(IllegalArgumentException.class, () -> appointmentService.book(
                patient, new BookAppointmentRequest(20L, "2030-01-07", "09:00", "Early")));

        // Misaligned slot (10:15 on default 30-min grid)
        assertThrows(IllegalArgumentException.class, () -> appointmentService.book(
                patient, new BookAppointmentRequest(20L, "2030-01-07", "10:15", "Misaligned")));

        // Weekend (2030-01-12 is Saturday, inactive by default)
        assertThrows(IllegalArgumentException.class, () -> appointmentService.book(
                patient, new BookAppointmentRequest(20L, "2030-01-12", "10:00", "Weekend")));

        // Outside clinic window (17:00 end means last 30-min slot is 16:30)
        assertThrows(IllegalArgumentException.class, () -> appointmentService.book(
                patient, new BookAppointmentRequest(20L, "2030-01-07", "17:00", "After hours")));

        // Bad date format
        assertThrows(IllegalArgumentException.class, () -> appointmentService.book(
                patient, new BookAppointmentRequest(20L, "07-01-2030", "10:00", "Bad date")));
    }

    @Test
    void appointmentStateMachineRejectsDisallowedTransitionsAndTerminalReschedules() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        DoctorRepository doctors = mock(DoctorRepository.class);
        AccountRepository accounts = mock(AccountRepository.class);
        DoctorAvailabilityRepository availabilities = mock(DoctorAvailabilityRepository.class);
        AppointmentSlotRepository slots = mock(AppointmentSlotRepository.class);
        BookingIdempotencyRepository idempotency = mock(BookingIdempotencyRepository.class);
        AccessPolicy access = new AccessPolicy(appointments);
        DoctorAvailabilityService availabilityService = new DoctorAvailabilityService(
                doctors, accounts, availabilities, slots, access, FIXED_CLOCK);
        AppointmentService service = new AppointmentService(
                appointments, doctors, mock(UserRepository.class), mock(PaymentRepository.class),
                accounts, access, availabilityService, slots, idempotency);

        AccountPrincipal doctorCaller = new AccountPrincipal(3L, "doc@example.org", "h", Account.Role.DOCTOR, 20L);
        AccountPrincipal patientCaller = new AccountPrincipal(4L, "pat@example.org", "h", Account.Role.PATIENT, 10L);

        Appointment completed = new Appointment(10L, 20L, LocalDateTime.of(2030, 1, 8, 10, 0), "Done");
        completed.setId(1L);
        completed.setStatus(Appointment.Status.COMPLETED);
        when(appointments.findById(1L)).thenReturn(Optional.of(completed));

        assertThrows(SchedulingConflictException.class, () -> service.updateStatus(
                doctorCaller, 1L, new UpdateAppointmentStatusRequest(Appointment.Status.CANCELLED, "Too late")));
        assertThrows(SchedulingConflictException.class, () -> service.updateStatus(
                doctorCaller, 1L, new UpdateAppointmentStatusRequest(Appointment.Status.SCHEDULED, null)));
        assertThrows(SchedulingConflictException.class, () -> service.cancel(patientCaller, 1L));

        Appointment cancelled = new Appointment(10L, 20L, LocalDateTime.of(2030, 1, 8, 11, 0), "Cancelled");
        cancelled.setId(2L);
        cancelled.setStatus(Appointment.Status.CANCELLED);
        when(appointments.findById(2L)).thenReturn(Optional.of(cancelled));

        assertThrows(SchedulingConflictException.class, () -> service.updateStatus(
                doctorCaller, 2L, new UpdateAppointmentStatusRequest(Appointment.Status.COMPLETED, null)));
        assertThrows(SchedulingConflictException.class, () -> service.updateStatus(
                doctorCaller, 2L, new UpdateAppointmentStatusRequest(Appointment.Status.SCHEDULED, null)));
        assertThrows(SchedulingConflictException.class, () -> service.cancel(patientCaller, 2L));

        Appointment scheduled = new Appointment(10L, 20L, LocalDateTime.of(2030, 1, 8, 12, 0), "Booked");
        scheduled.setId(3L);
        when(appointments.findById(3L)).thenReturn(Optional.of(scheduled));

        assertThrows(AccessDeniedException.class, () -> service.updateStatus(
                patientCaller, 3L, new UpdateAppointmentStatusRequest(Appointment.Status.COMPLETED, null)));
        assertThrows(SchedulingConflictException.class, () -> service.updateStatus(
                doctorCaller, 3L, new UpdateAppointmentStatusRequest(Appointment.Status.SCHEDULED, null)));
    }
}

package com.mediway.backend.scheduling;

import com.mediway.backend.entity.Doctor;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.scheduling.AppointmentDtos.AvailabilityRuleDto;
import com.mediway.backend.scheduling.AppointmentDtos.DoctorAvailabilityResponse;
import com.mediway.backend.scheduling.AppointmentDtos.DoctorDaySlotsResponse;
import com.mediway.backend.scheduling.AppointmentDtos.SlotView;
import com.mediway.backend.scheduling.AppointmentDtos.UpdateDoctorAvailabilityRequest;
import com.mediway.backend.security.AccessPolicy;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DoctorAvailabilityService {
    public static final int DEFAULT_SLOT_DURATION_MINUTES = 30;
    public static final LocalTime DEFAULT_START_TIME = LocalTime.of(9, 0);
    public static final LocalTime DEFAULT_END_TIME = LocalTime.of(17, 0);
    private static final Set<Integer> ALLOWED_DURATIONS = Set.of(15, 20, 30, 45, 60);
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final DoctorRepository doctors;
    private final AccountRepository accounts;
    private final DoctorAvailabilityRepository availabilities;
    private final AppointmentSlotRepository slots;
    private final AccessPolicy access;
    private final Clock clinicClock;

    public DoctorAvailabilityService(
            DoctorRepository doctors,
            AccountRepository accounts,
            DoctorAvailabilityRepository availabilities,
            AppointmentSlotRepository slots,
            AccessPolicy access,
            Clock clinicClock) {
        this.doctors = doctors;
        this.accounts = accounts;
        this.availabilities = availabilities;
        this.slots = slots;
        this.access = access;
        this.clinicClock = clinicClock != null ? clinicClock : Clock.systemUTC();
    }

    public record ResolvedSlotWindow(LocalDateTime slotStart, LocalDateTime slotEnd, int durationMinutes) { }

    public String clinicTimezone() {
        return clinicClock.getZone().getId();
    }

    public LocalDateTime nowInClinic() {
        return LocalDateTime.now(clinicClock);
    }

    public LocalDate todayInClinic() {
        return LocalDate.now(clinicClock);
    }

    @Transactional(readOnly = true)
    public DoctorAvailabilityResponse getSchedule(Long doctorId) {
        requireDoctorExists(doctorId);
        return new DoctorAvailabilityResponse(doctorId, clinicTimezone(), effectiveRules(doctorId));
    }

    @Transactional
    public DoctorAvailabilityResponse updateSchedule(
            AccountPrincipal caller, Long doctorId, UpdateDoctorAvailabilityRequest request) {
        access.require(access.admin(caller)
                || (caller.role() == Account.Role.DOCTOR && doctorId.equals(caller.profileId())));
        doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Doctor not found"));
        requireDoctorExists(doctorId);

        Map<DayOfWeek, AvailabilityRuleDto> requestedByDay = new EnumMap<>(DayOfWeek.class);
        for (AvailabilityRuleDto rule : request.rules()) {
            if (requestedByDay.containsKey(rule.dayOfWeek())) {
                throw new IllegalArgumentException("Duplicate schedule entry for " + rule.dayOfWeek());
            }
            validateRule(rule);
            requestedByDay.put(rule.dayOfWeek(), rule);
        }

        Map<DayOfWeek, DoctorAvailability> existingByDay = availabilities.findByDoctorIdOrderByDayOfWeekAsc(doctorId)
                .stream()
                .collect(Collectors.toMap(DoctorAvailability::getDayOfWeek, Function.identity()));

        LocalDateTime now = nowInClinic();
        List<DoctorAvailability> toSave = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            AvailabilityRuleDto input = requestedByDay.get(day);
            DoctorAvailability entity = existingByDay.getOrDefault(day, new DoctorAvailability());
            entity.setDoctorId(doctorId);
            entity.setDayOfWeek(day);
            if (input != null) {
                entity.setActive(input.active());
                entity.setStartTime(input.startTime());
                entity.setEndTime(input.endTime());
                entity.setSlotDurationMinutes(input.slotDurationMinutes());
            } else {
                entity.setActive(false);
                entity.setStartTime(DEFAULT_START_TIME);
                entity.setEndTime(DEFAULT_END_TIME);
                entity.setSlotDurationMinutes(DEFAULT_SLOT_DURATION_MINUTES);
            }
            if (entity.getCreatedAt() == null) {
                entity.setCreatedAt(now);
            }
            entity.setUpdatedAt(now);
            toSave.add(entity);
        }
        availabilities.saveAll(toSave);
        return new DoctorAvailabilityResponse(doctorId, clinicTimezone(), effectiveRules(doctorId));
    }

    @Transactional(readOnly = true)
    public DoctorDaySlotsResponse getDaySlots(Long doctorId, LocalDate requestedDate) {
        Doctor doctor = doctors.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Doctor not found"));
        boolean enabled = accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, doctorId);
        if (!enabled) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Doctor not found");
        }
        LocalDate date = requestedDate != null ? requestedDate : todayInClinic();
        boolean doctorAvailable = Boolean.TRUE.equals(doctor.getAvailable());
        AvailabilityRuleDto rule = effectiveRuleForDay(doctorId, date.getDayOfWeek());
        List<SlotView> views = computeSlotViews(doctorId, date, rule, doctorAvailable);
        return new DoctorDaySlotsResponse(
                doctorId,
                date,
                clinicTimezone(),
                rule.slotDurationMinutes(),
                doctorAvailable,
                views);
    }

    @Transactional(readOnly = true)
    public List<SlotView> listBookableSlots(Long doctorId, LocalDate date, boolean doctorAvailable) {
        AvailabilityRuleDto rule = effectiveRuleForDay(doctorId, date.getDayOfWeek());
        return computeSlotViews(doctorId, date, rule, doctorAvailable).stream()
                .filter(SlotView::bookable)
                .toList();
    }

    public ResolvedSlotWindow validateRequestedSlot(Long doctorId, LocalDate date, LocalTime requestedTime) {
        if (requestedTime.getSecond() != 0 || requestedTime.getNano() != 0) {
            throw new IllegalArgumentException("Appointment time must match discrete slot start times (HH:mm)");
        }
        AvailabilityRuleDto rule = effectiveRuleForDay(doctorId, date.getDayOfWeek());
        if (!rule.active()) {
            throw new IllegalArgumentException("Doctor is not scheduled to work on " + date.getDayOfWeek());
        }
        int duration = rule.slotDurationMinutes();
        LocalDateTime slotStart = LocalDateTime.of(date, requestedTime);
        long minutesFromOpen = Duration.between(rule.startTime(), requestedTime).toMinutes();
        if (requestedTime.isBefore(rule.startTime())
                || slotStart.plusMinutes(duration).isAfter(date.atTime(rule.endTime()))
                || minutesFromOpen % duration != 0) {
            throw new IllegalArgumentException(
                    "Appointment time must align with a " + duration + "-minute slot between "
                            + rule.startTime().format(HH_MM) + " and " + rule.endTime().format(HH_MM));
        }
        if (!slotStart.isAfter(nowInClinic())) {
            throw new IllegalArgumentException("Appointment must be in the future");
        }
        return new ResolvedSlotWindow(slotStart, slotStart.plusMinutes(duration), duration);
    }

    private List<SlotView> computeSlotViews(
            Long doctorId, LocalDate date, AvailabilityRuleDto rule, boolean doctorAvailable) {
        if (!rule.active()) {
            return List.of();
        }
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();
        List<AppointmentSlot> occupied = slots.occupiedDuring(doctorId, dayStart, dayEnd);

        LocalDateTime now = nowInClinic();
        int duration = rule.slotDurationMinutes();
        List<SlotView> result = new ArrayList<>();
        LocalTime cursor = rule.startTime();
        while (Duration.between(cursor, rule.endTime()).toMinutes() >= duration) {
            LocalDateTime start = LocalDateTime.of(date, cursor);
            LocalDateTime end = start.plusMinutes(duration);
            String status;
            boolean bookable;
            if (!start.isAfter(now)) {
                status = "PAST";
                bookable = false;
            } else if (!doctorAvailable) {
                status = "UNAVAILABLE";
                bookable = false;
            } else {
                AppointmentSlot materialized = occupied.stream()
                        .filter(slot -> slot.getSlotStart().isBefore(end) && slot.getSlotEnd().isAfter(start))
                        .findFirst().orElse(null);
                if (materialized != null) {
                    status = materialized.getStatus().name();
                    bookable = false;
                } else {
                    status = AppointmentSlot.Status.AVAILABLE.name();
                    bookable = true;
                }
            }
            result.add(new SlotView(cursor.format(HH_MM), cursor.plusMinutes(duration).format(HH_MM), start, status, bookable));
            cursor = cursor.plusMinutes(duration);
        }
        return result;
    }

    private List<AvailabilityRuleDto> effectiveRules(Long doctorId) {
        List<DoctorAvailability> rows = availabilities.findByDoctorIdOrderByDayOfWeekAsc(doctorId);
        if (rows.isEmpty()) {
            List<AvailabilityRuleDto> defaults = new ArrayList<>();
            for (DayOfWeek day : DayOfWeek.values()) {
                defaults.add(defaultRule(day));
            }
            return defaults;
        }
        Map<DayOfWeek, DoctorAvailability> byDay = rows.stream()
                .collect(Collectors.toMap(DoctorAvailability::getDayOfWeek, Function.identity(), (a, b) -> a));
        List<AvailabilityRuleDto> configured = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            DoctorAvailability row = byDay.get(day);
            if (row != null) {
                configured.add(new AvailabilityRuleDto(
                        row.getDayOfWeek(),
                        Boolean.TRUE.equals(row.getActive()),
                        row.getStartTime(),
                        row.getEndTime(),
                        row.getSlotDurationMinutes()));
            } else {
                configured.add(new AvailabilityRuleDto(
                        day, false, DEFAULT_START_TIME, DEFAULT_END_TIME, DEFAULT_SLOT_DURATION_MINUTES));
            }
        }
        return configured;
    }

    private AvailabilityRuleDto effectiveRuleForDay(Long doctorId, DayOfWeek day) {
        List<DoctorAvailability> rows = availabilities.findByDoctorIdOrderByDayOfWeekAsc(doctorId);
        if (rows.isEmpty()) {
            return defaultRule(day);
        }
        return rows.stream()
                .filter(r -> r.getDayOfWeek() == day)
                .findFirst()
                .map(r -> new AvailabilityRuleDto(
                        r.getDayOfWeek(),
                        Boolean.TRUE.equals(r.getActive()),
                        r.getStartTime(),
                        r.getEndTime(),
                        r.getSlotDurationMinutes()))
                .orElseGet(() -> new AvailabilityRuleDto(
                        day, false, DEFAULT_START_TIME, DEFAULT_END_TIME, DEFAULT_SLOT_DURATION_MINUTES));
    }

    private static AvailabilityRuleDto defaultRule(DayOfWeek day) {
        boolean weekday = day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY;
        return new AvailabilityRuleDto(day, weekday, DEFAULT_START_TIME, DEFAULT_END_TIME, DEFAULT_SLOT_DURATION_MINUTES);
    }

    private static void validateRule(AvailabilityRuleDto rule) {
        if (!ALLOWED_DURATIONS.contains(rule.slotDurationMinutes())) {
            throw new IllegalArgumentException("Slot duration must be one of 15, 20, 30, 45, or 60 minutes");
        }
        if (rule.startTime().getSecond() != 0 || rule.startTime().getNano() != 0
                || rule.endTime().getSecond() != 0 || rule.endTime().getNano() != 0) {
            throw new IllegalArgumentException("Schedule start and end times must not include seconds");
        }
        if (!rule.endTime().isAfter(rule.startTime())) {
            throw new IllegalArgumentException("Schedule end time must be after start time for " + rule.dayOfWeek());
        }
        if (rule.active() && Duration.between(rule.startTime(), rule.endTime()).toMinutes() < rule.slotDurationMinutes()) {
            throw new IllegalArgumentException("Schedule window is shorter than one slot on " + rule.dayOfWeek());
        }
    }

    private void requireDoctorExists(Long doctorId) {
        if (!doctors.existsById(doctorId)
                || !accounts.existsByRoleAndProfileIdAndEnabledTrue(Account.Role.DOCTOR, doctorId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Doctor not found");
        }
    }
}

-- Run with application writers stopped. Abort before changing bookings if the
-- existing history cannot be represented by non-overlapping reservations.
CREATE TEMPORARY TABLE slot_migration_check (
    conflicts BIGINT NOT NULL,
    CONSTRAINT ck_existing_appointment_overlap CHECK (conflicts = 0)
);

INSERT INTO slot_migration_check
SELECT COUNT(*)
FROM appointments a
JOIN appointments b ON b.doctor_id = a.doctor_id AND b.id > a.id
    AND a.appointment_date < TIMESTAMPADD(MINUTE, b.slot_duration_minutes, b.appointment_date)
    AND b.appointment_date < TIMESTAMPADD(MINUTE, a.slot_duration_minutes, a.appointment_date)
WHERE a.status <> 'CANCELLED' AND b.status <> 'CANCELLED';

INSERT INTO slot_migration_check
SELECT COUNT(*)
FROM appointments a
JOIN appointment_slots s ON s.doctor_id = a.doctor_id
    AND s.slot_start < TIMESTAMPADD(MINUTE, a.slot_duration_minutes, a.appointment_date)
    AND s.slot_end > a.appointment_date
WHERE a.status <> 'CANCELLED' AND s.status = 'BLOCKED';

DROP TEMPORARY TABLE slot_migration_check;

-- Clear stale reservations with no corresponding active visit.
UPDATE appointment_slots s
LEFT JOIN appointments a ON a.doctor_id = s.doctor_id
    AND a.appointment_date = s.slot_start AND a.status <> 'CANCELLED'
SET s.status = 'AVAILABLE', s.version = s.version + 1, s.updated_at = CURRENT_TIMESTAMP(6)
WHERE s.status = 'RESERVED' AND a.id IS NULL;

INSERT INTO appointment_slots (doctor_id, slot_start, slot_end, duration_minutes, status, created_at, updated_at)
SELECT a.doctor_id, a.appointment_date,
       TIMESTAMPADD(MINUTE, a.slot_duration_minutes, a.appointment_date),
       a.slot_duration_minutes, 'RESERVED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
FROM appointments a
LEFT JOIN appointment_slots s ON s.doctor_id = a.doctor_id AND s.slot_start = a.appointment_date
WHERE a.status <> 'CANCELLED' AND s.id IS NULL;

UPDATE appointment_slots s
JOIN appointments a ON a.doctor_id = s.doctor_id AND a.appointment_date = s.slot_start
SET s.status = 'RESERVED', s.duration_minutes = a.slot_duration_minutes,
    s.slot_end = TIMESTAMPADD(MINUTE, a.slot_duration_minutes, a.appointment_date),
    s.version = s.version + 1, s.updated_at = CURRENT_TIMESTAMP(6)
WHERE a.status <> 'CANCELLED' AND (s.status <> 'RESERVED'
    OR s.duration_minutes <> a.slot_duration_minutes
    OR s.slot_end <> TIMESTAMPADD(MINUTE, a.slot_duration_minutes, a.appointment_date));

UPDATE appointments a
JOIN appointment_slots s ON s.doctor_id = a.doctor_id AND s.slot_start = a.appointment_date
SET a.slot_id = s.id, a.active_slot_id = s.id
WHERE a.status <> 'CANCELLED' AND (a.slot_id IS NULL OR a.active_slot_id IS NULL);

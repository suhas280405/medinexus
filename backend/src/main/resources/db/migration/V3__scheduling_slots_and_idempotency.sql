-- Phase 4: Doctor availability schedules, discrete appointment slots, atomic reservation keys, and booking idempotency.

CREATE TABLE doctor_availability (
    id BIGINT NOT NULL AUTO_INCREMENT,
    doctor_id BIGINT NOT NULL,
    day_of_week ENUM('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY') NOT NULL,
    start_time TIME(6) NOT NULL,
    end_time TIME(6) NOT NULL,
    slot_duration_minutes INT NOT NULL,
    active BIT(1) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_doctor_availability_doctor_day UNIQUE (doctor_id, day_of_week),
    CONSTRAINT fk_doctor_availability_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT ck_doctor_availability_duration CHECK (slot_duration_minutes IN (15, 20, 30, 45, 60)),
    CONSTRAINT ck_doctor_availability_times CHECK (end_time > start_time)
);

CREATE INDEX idx_doctor_availability_doctor_active ON doctor_availability (doctor_id, active);

CREATE TABLE appointment_slots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    doctor_id BIGINT NOT NULL,
    slot_start DATETIME(6) NOT NULL,
    slot_end DATETIME(6) NOT NULL,
    duration_minutes INT NOT NULL,
    status ENUM('AVAILABLE', 'RESERVED', 'BLOCKED') NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_appointment_slots_doctor_start UNIQUE (doctor_id, slot_start),
    CONSTRAINT fk_appointment_slots_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT ck_appointment_slots_duration CHECK (duration_minutes IN (15, 20, 30, 45, 60)),
    CONSTRAINT ck_appointment_slots_window CHECK (slot_end > slot_start)
);

CREATE INDEX idx_appointment_slots_doctor_start_status ON appointment_slots (doctor_id, slot_start, status);

ALTER TABLE appointments
    ADD COLUMN slot_id BIGINT NULL,
    ADD COLUMN active_slot_id BIGINT NULL,
    ADD COLUMN slot_duration_minutes INT NOT NULL DEFAULT 30,
    ADD COLUMN cancellation_reason VARCHAR(500) NULL,
    ADD COLUMN updated_at DATETIME(6) NULL,
    ADD CONSTRAINT uk_appointments_active_slot UNIQUE (active_slot_id),
    ADD CONSTRAINT fk_appointments_slot FOREIGN KEY (slot_id) REFERENCES appointment_slots (id);

CREATE TABLE booking_idempotency_keys (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_account_id BIGINT NOT NULL,
    scope VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    appointment_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_booking_idempotency_actor_scope_key UNIQUE (actor_account_id, scope, idempotency_key),
    CONSTRAINT fk_booking_idempotency_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id)
);

CREATE INDEX idx_booking_idempotency_appointment ON booking_idempotency_keys (appointment_id);

-- Phase 7/8 base: Transactional outbox for appointment confirmation, rescheduling, and cancellation notifications.
-- Intentionally excludes clinical fields (notes, diagnosis, prescription, cancellation reasons).

CREATE TABLE notification_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id VARCHAR(64) NOT NULL,
    event_type ENUM('APPOINTMENT_BOOKED', 'APPOINTMENT_RESCHEDULED', 'APPOINTMENT_CANCELLED') NOT NULL,
    appointment_id BIGINT NOT NULL,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    recipient_email VARCHAR(254) NOT NULL,
    recipient_name VARCHAR(100) NOT NULL,
    doctor_name VARCHAR(100) NULL,
    appointment_start DATETIME(6) NOT NULL,
    clinic_timezone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    correlation_id VARCHAR(64) NOT NULL,
    status ENUM('PENDING', 'PROCESSING', 'SENT', 'DEAD_LETTER') NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    last_error VARCHAR(500) NULL,
    sent_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_notification_outbox_event_id UNIQUE (event_id),
    CONSTRAINT fk_notification_outbox_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id)
);

CREATE INDEX idx_notification_outbox_dispatch ON notification_outbox (status, next_attempt_at, id);
CREATE INDEX idx_notification_outbox_appointment ON notification_outbox (appointment_id);

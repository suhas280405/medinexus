-- Phase 5: Clinical correction history, non-clinical audit trail, explicit currency/provider billing metadata, and reconciliation state.

ALTER TABLE medical_records
    ADD COLUMN current_revision INT NOT NULL DEFAULT 1,
    ADD COLUMN updated_at DATETIME(6) NULL,
    ADD COLUMN last_corrected_by_doctor_id BIGINT NULL,
    ADD COLUMN correction_reason VARCHAR(500) NULL,
    ADD COLUMN voided BIT(1) NOT NULL DEFAULT b'0';

CREATE INDEX idx_medical_records_voided ON medical_records (voided);

CREATE TABLE medical_record_revisions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    medical_record_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    action ENUM('CREATED', 'CORRECTED', 'VOIDED') NOT NULL,
    diagnosis TEXT NULL,
    treatment TEXT NULL,
    prescription TEXT NULL,
    notes TEXT NULL,
    author_account_id BIGINT NOT NULL,
    author_doctor_id BIGINT NULL,
    correction_reason VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_record_revisions_record_rev UNIQUE (medical_record_id, revision_number),
    CONSTRAINT fk_record_revisions_record FOREIGN KEY (medical_record_id) REFERENCES medical_records (id)
);

CREATE INDEX idx_record_revisions_record_created ON medical_record_revisions (medical_record_id, created_at);

CREATE TABLE audit_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_account_id BIGINT NULL,
    actor_role VARCHAR(32) NOT NULL,
    action VARCHAR(64) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id BIGINT NULL,
    outcome VARCHAR(24) NOT NULL,
    correlation_id VARCHAR(64) NULL,
    metadata_summary VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id)
);

CREATE INDEX idx_audit_events_resource ON audit_events (resource_type, resource_id, created_at);
CREATE INDEX idx_audit_events_actor_created ON audit_events (actor_account_id, created_at);

ALTER TABLE payments
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    ADD COLUMN provider_mode ENUM('SIMULATED', 'PAYPAL_SANDBOX') NOT NULL DEFAULT 'SIMULATED',
    ADD COLUMN provider_confirmed BIT(1) NOT NULL DEFAULT b'0',
    ADD COLUMN reconciliation_status ENUM('NONE', 'PROVIDER_CAPTURED_LOCAL_PENDING', 'RECONCILED', 'PROVIDER_FAILED') NOT NULL DEFAULT 'NONE',
    ADD COLUMN completed_appointment_id BIGINT NULL,
    ADD COLUMN failure_reason VARCHAR(500) NULL,
    ADD COLUMN updated_at DATETIME(6) NULL,
    ADD CONSTRAINT uk_payments_completed_appointment UNIQUE (completed_appointment_id);

ALTER TABLE receipts
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    ADD COLUMN provider_mode ENUM('SIMULATED', 'PAYPAL_SANDBOX') NOT NULL DEFAULT 'SIMULATED',
    ADD COLUMN provider_confirmed BIT(1) NOT NULL DEFAULT b'0';

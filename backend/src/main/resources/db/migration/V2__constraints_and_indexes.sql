-- Phase 3 relational integrity: query indexes and foreign keys across core tables.
-- Note: accounts.profile_id is polymorphic (users.id for PATIENT, doctors.id for DOCTOR, NULL for ADMIN)
-- and is enforced by Identity / AccountService invariants rather than a single SQL FK.

CREATE INDEX idx_accounts_role_enabled ON accounts (role, enabled);
CREATE INDEX idx_accounts_profile_role ON accounts (profile_id, role);

CREATE INDEX idx_appointments_patient_date ON appointments (patient_id, appointment_date);
CREATE INDEX idx_appointments_doctor_date ON appointments (doctor_id, appointment_date);
CREATE INDEX idx_appointments_status ON appointments (status);

ALTER TABLE appointments
    ADD CONSTRAINT fk_appointments_patient FOREIGN KEY (patient_id) REFERENCES users (id),
    ADD CONSTRAINT fk_appointments_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id);

CREATE INDEX idx_medical_records_patient_date ON medical_records (patient_id, record_date);
CREATE INDEX idx_medical_records_doctor_date ON medical_records (doctor_id, record_date);
CREATE INDEX idx_medical_records_appointment ON medical_records (appointment_id);

ALTER TABLE medical_records
    ADD CONSTRAINT fk_medical_records_patient FOREIGN KEY (patient_id) REFERENCES users (id),
    ADD CONSTRAINT fk_medical_records_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    ADD CONSTRAINT fk_medical_records_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id);

CREATE INDEX idx_payments_user_date ON payments (user_id, payment_date);
CREATE INDEX idx_payments_appointment_date ON payments (appointment_id, payment_date);
CREATE INDEX idx_payments_status ON payments (status);
CREATE INDEX idx_payments_paypal_id ON payments (paypal_payment_id);

ALTER TABLE payments
    ADD CONSTRAINT fk_payments_user FOREIGN KEY (user_id) REFERENCES users (id),
    ADD CONSTRAINT fk_payments_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id);

CREATE INDEX idx_receipts_user_issue ON receipts (user_id, issue_date);
CREATE INDEX idx_receipts_appointment ON receipts (appointment_id);

ALTER TABLE receipts
    ADD CONSTRAINT uk_receipts_payment_id UNIQUE (payment_id),
    ADD CONSTRAINT fk_receipts_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
    ADD CONSTRAINT fk_receipts_user FOREIGN KEY (user_id) REFERENCES users (id),
    ADD CONSTRAINT fk_receipts_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id);

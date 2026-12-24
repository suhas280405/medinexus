-- Phase 2 baseline schema matching JPA entities prior to Phase 3 constraints.
-- Existing Phase 2 databases adopt this baseline via Flyway baseline-on-migrate=true (version 1).

CREATE TABLE IF NOT EXISTS accounts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(254) NOT NULL,
    enabled BIT(1) NOT NULL,
    name VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    profile_id BIGINT NULL,
    role ENUM('PATIENT', 'DOCTOR', 'ADMIN') NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_accounts_email UNIQUE (email)
);

CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    address VARCHAR(500) NULL,
    allergies TEXT NULL,
    blood_type VARCHAR(5) NULL,
    created_at DATETIME(6) NULL,
    date_of_birth DATE NULL,
    email VARCHAR(100) NOT NULL,
    emergency_contact VARCHAR(100) NULL,
    emergency_phone VARCHAR(20) NULL,
    gender VARCHAR(10) NULL,
    medications TEXT NULL,
    name VARCHAR(100) NOT NULL,
    password VARCHAR(255) NOT NULL,
    phone VARCHAR(20) NULL,
    profile_picture VARCHAR(500) NULL,
    qr_code TEXT NULL,
    role ENUM('ADMIN', 'DOCTOR', 'PATIENT') NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE IF NOT EXISTS doctors (
    id BIGINT NOT NULL AUTO_INCREMENT,
    available BIT(1) NOT NULL,
    created_at DATETIME(6) NULL,
    email VARCHAR(100) NOT NULL,
    name VARCHAR(100) NOT NULL,
    password VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NULL,
    photo LONGBLOB NULL,
    photo_content_type VARCHAR(100) NULL,
    specialization VARCHAR(100) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_doctors_email UNIQUE (email)
);

CREATE TABLE IF NOT EXISTS admins (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NULL,
    email VARCHAR(100) NOT NULL,
    name VARCHAR(100) NOT NULL,
    password VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_admins_email UNIQUE (email)
);

CREATE TABLE IF NOT EXISTS appointments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appointment_date DATETIME(6) NOT NULL,
    created_at DATETIME(6) NULL,
    doctor_id BIGINT NOT NULL,
    notes VARCHAR(1000) NULL,
    patient_id BIGINT NOT NULL,
    status ENUM('SCHEDULED', 'COMPLETED', 'CANCELLED') NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS medical_records (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appointment_id BIGINT NULL,
    diagnosis TEXT NULL,
    doctor_id BIGINT NOT NULL,
    notes TEXT NULL,
    patient_id BIGINT NOT NULL,
    prescription TEXT NULL,
    record_date DATETIME(6) NULL,
    treatment TEXT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS payments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    amount DECIMAL(10, 2) NOT NULL,
    appointment_id BIGINT NOT NULL,
    payment_date DATETIME(6) NULL,
    payment_method VARCHAR(50) NULL,
    paypal_payment_id VARCHAR(100) NULL,
    status ENUM('PENDING', 'COMPLETED', 'FAILED') NOT NULL,
    transaction_id VARCHAR(100) NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    amount DECIMAL(10, 2) NOT NULL,
    appointment_id BIGINT NOT NULL,
    doctor_name VARCHAR(100) NULL,
    issue_date DATETIME(6) NOT NULL,
    patient_email VARCHAR(100) NULL,
    patient_name VARCHAR(100) NOT NULL,
    payment_id BIGINT NOT NULL,
    payment_method VARCHAR(50) NULL,
    qr_code VARCHAR(200) NULL,
    receipt_number VARCHAR(20) NOT NULL,
    service_description VARCHAR(500) NULL,
    transaction_id VARCHAR(100) NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_receipts_receipt_number UNIQUE (receipt_number)
);

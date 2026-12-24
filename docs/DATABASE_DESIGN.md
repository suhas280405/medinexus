# MediNexus Database Design & Concurrency Analysis

## 1. Relational Entity-Relationship Diagram

MediNexus models healthcare operations across 7 primary entities. In the current implementation, foreign keys are modeled as flat ID references (`patientId`, `doctorId`, `appointmentId`, `userId`) rather than bidirectional JPA associations (`@ManyToOne`, `@OneToMany`).

```mermaid
erDiagram
    USERS ||--o{ APPOINTMENTS : "books (patientId)"
    USERS ||--o{ PAYMENTS : "pays (userId)"
    USERS ||--o{ MEDICAL_RECORDS : "receives (patientId)"
    DOCTORS ||--o{ APPOINTMENTS : "attends (doctorId)"
    DOCTORS ||--o{ MEDICAL_RECORDS : "writes (doctorId)"
    APPOINTMENTS ||--o{ PAYMENTS : "invoiced via (appointmentId)"
    PAYMENTS ||--o| RECEIPTS : "generates (paymentId)"

    USERS {
        bigint id PK
        varchar name
        varchar email UK
        varchar password
        varchar role "PATIENT | DOCTOR | ADMIN"
        varchar phone
        varchar address
        datetime created_at
        datetime updated_at
    }

    DOCTORS {
        bigint id PK
        varchar name
        varchar email UK
        varchar password
        varchar specialization
        varchar phone
        varchar room_number
        decimal consultation_fee
        varchar available_days
        varchar available_time
        varchar status "AVAILABLE | BUSY | ON_LEAVE"
        datetime created_at
    }

    APPOINTMENTS {
        bigint id PK
        bigint patient_id FK
        bigint doctor_id FK
        datetime appointment_date
        varchar status "SCHEDULED | COMPLETED | CANCELLED"
        varchar notes
        datetime created_at
    }

    PAYMENTS {
        bigint id PK
        bigint appointment_id FK
        bigint user_id FK
        decimal amount
        varchar status "PENDING | COMPLETED | FAILED | REFUNDED"
        varchar payment_method "PAYPAL"
        varchar transaction_id
        varchar payer_id
        varchar approval_url
        datetime payment_date
        datetime created_at
    }

    RECEIPTS {
        bigint id PK
        varchar receipt_number UK
        bigint payment_id FK
        bigint user_id FK
        bigint appointment_id FK
        decimal amount
        varchar status
        varchar payment_method
        varchar qr_code_data
        varchar pdf_file_path
        datetime receipt_date
        datetime created_at
    }

    MEDICAL_RECORDS {
        bigint id PK
        bigint patient_id FK
        bigint doctor_id FK
        varchar diagnosis
        varchar treatment
        varchar prescription
        text notes
        datetime record_date
        datetime created_at
    }

    ADMINS {
        bigint id PK
        varchar name
        varchar email UK
        varchar password
        varchar role "ADMIN"
        datetime created_at
    }
```

---

## 2. JPA Mapping & Schema Characteristics

1. **Identity Generation**:
   - Every entity utilizes `@GeneratedValue(strategy = GenerationType.IDENTITY)`, mapping to MySQL's native `AUTO_INCREMENT` primary keys.
2. **Enum Mapping**:
   - Status fields use `@Enumerated(EnumType.STRING)` (e.g., `Appointment.Status`, `Payment.Status`). This stores readable string values like `'SCHEDULED'` and `'COMPLETED'` in the MySQL column rather than ordinal integers, protecting the database from enum reordering corruption.
3. **Temporal Mapping**:
   - Entities utilize `java.time.LocalDateTime` without explicit Hibernate type annotators, which maps cleanly to MySQL 8 `DATETIME(6)`.
   - Creation audit times are managed via JPA lifecycle callbacks `@PrePersist` and `@PreUpdate`.
4. **Decoupled Relational IDs**:
   - Instead of JPA `@ManyToOne` join columns with automated cascade behaviors, the developers intentionally chose scalar foreign key fields:
     ```java
     @Column(name = "patient_id", nullable = false)
     private Long patientId;

     @Column(name = "doctor_id", nullable = false)
     private Long doctorId;
     ```
   - **Advantage**: Avoids common JPA traps such as accidental `FetchType.EAGER` N+1 query storms, cyclic JSON serialization issues during Jackson marshalling, and complex detached entity merge errors.
   - **Trade-off**: Requires explicit application-level queries (e.g., `doctorRepository.findById(appointment.getDoctorId())`) to hydrate relational details.

---

## 3. Concurrency, Transaction Boundaries, and Double-Booking Analysis

### A. Current Appointment Booking Implementation
In `SimpleAppointmentController.java`:
```java
@PostMapping
public ResponseEntity<?> createAppointment(
        @RequestHeader(value = "X-User-Id", required = false) Long userId,
        @RequestBody Map<String, Object> request) {
    ...
    Appointment appointment = new Appointment();
    appointment.setPatientId(userId);
    appointment.setDoctorId(doctorId);
    appointment.setAppointmentDate(appointmentDateTime);
    appointment.setNotes(reason);
    appointment.setStatus(Appointment.Status.SCHEDULED);

    Appointment savedAppointment = appointmentRepository.save(appointment);
    return ResponseEntity.ok(appointmentToMap(savedAppointment));
}
```

### B. Identified Double-Booking & Race Condition Risks
1. **Lack of Database Unique Constraint**:
   - There is currently no database-level unique constraint on `(doctor_id, appointment_date)`.
   - If two patients submit booking requests for Dr. Smith at `2026-10-15 14:00` at the exact same millisecond, both requests will succeed and create duplicate appointment rows.
2. **Absence of `@Transactional` Isolation**:
   - The method does not perform an existence query before saving, and even if it did (`if (existsByDoctorIdAndDate)`), without a database lock or transactional isolation, a classic **Time-of-Check to Time-of-Use (TOCTOU)** race condition exists.
3. **Optimistic Locking (`@Version`) Absence**:
   - The `Appointment` entity does not contain a `@Version private Long version;` field. Consequently, Hibernate does not perform optimistic concurrency control on conflicting updates.

### C. Recommended Enterprise Solution for Double-Booking
To solve this in an interview or production setting, explain this 3-tier strategy:

1. **Database-Level Constraint**:
   ```sql
   ALTER TABLE appointments 
   ADD CONSTRAINT uk_doctor_slot 
   UNIQUE (doctor_id, appointment_date);
   ```
   If concurrent inserts occur, MySQL enforces uniqueness at the storage engine level, throwing a `DataIntegrityViolationException` on the second transaction.

2. **Optimistic Locking with Versioning**:
   ```java
   @Version
   private Long version;
   ```

3. **Pessimistic Slot Locking**:
   If booking involves calendar slots:
   ```java
   @Lock(LockModeType.PESSIMISTIC_WRITE)
   @Query("SELECT d FROM Doctor d WHERE d.id = :id")
   Optional<Doctor> findByIdWithLock(@Param("id") Long id);
   ```

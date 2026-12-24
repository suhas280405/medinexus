# Current architecture and code map

Snapshot: 2026-12-25. This describes the Phase 3 modular monolith working tree; check code and active profiles before changing it.

```text
React / Vite  -- session cookie + CSRF -->  Spring Boot (one deployable modular monolith)
                                              |-- security (filter chain, session revalidation, AccessPolicy, error handling)
                                              |-- identity (auth, accounts, directory, patient profile + QR)
                                              |-- audit (immutable non-clinical/non-credential operational event trail)
                                              |-- scheduling (availability, discrete slots, atomic locking, idempotency, rescheduling)
                                              |-- clinical (medical records, appointment links, immutable revision history)
                                              |-- billing (server-priced decimal currency, profile-gated simulation, PayPal sandbox gateway, local receipt reconciliation)
                                              |-- reporting (JPQL aggregate dashboard stats, CSV/PDF exports)
                                              +--> Flyway (V1/V2/V3/V4) + Spring Data JPA (validate) --> MySQL 8
```

This is a single Spring Boot modular monolith, not a microservice deployment. `backend/src/main/java/com/mediway/backend` and `mediway` names are historical; the repository/product is MediNexus. The frontend is under `frontend/src`. Java target 17, Spring Boot 3.4.10, Flyway, springdoc-openapi, React 19, Vite 7, and MySQL 8 are configured in the build.

## Active code paths

| Area | Start reading | Responsibility / caution |
| --- | --- | --- |
| Security & OpenAPI | [SimpleSecurityConfig](../backend/src/main/java/com/mediway/backend/config/SimpleSecurityConfig.java), [VerifiedIdentityFilter](../backend/src/main/java/com/mediway/backend/config/VerifiedIdentityFilter.java), [AccessPolicy](../backend/src/main/java/com/mediway/backend/security/AccessPolicy.java), [SecurityErrors](../backend/src/main/java/com/mediway/backend/security/SecurityErrors.java), [OpenApiConfig](../backend/src/main/java/com/mediway/backend/config/OpenApiConfig.java) | Default-deny filter chain (`/api/v1/**` and compatibility aliases), CSRF, sessions, role/object access, `VIA_DTO` page serialization, OpenAPI `/v3/api-docs` |
| Identity & Profiles | [SessionAuthController](../backend/src/main/java/com/mediway/backend/identity/SessionAuthController.java), [AccountService](../backend/src/main/java/com/mediway/backend/identity/AccountService.java), [PeopleController](../backend/src/main/java/com/mediway/backend/identity/PeopleController.java), [IdentityDirectoryService](../backend/src/main/java/com/mediway/backend/identity/IdentityDirectoryService.java), [ProfileController](../backend/src/main/java/com/mediway/backend/identity/ProfileController.java), [PatientProfileService](../backend/src/main/java/com/mediway/backend/identity/PatientProfileService.java) | Registration, login/me/logout/password change, BCrypt, doctor directory, admin provisioning/disable, patient profile DTOs, QR code, opt-in `AdminBootstrap` |
| Scheduling | [AppointmentController](../backend/src/main/java/com/mediway/backend/scheduling/AppointmentController.java), [AppointmentService](../backend/src/main/java/com/mediway/backend/scheduling/AppointmentService.java), [DoctorAvailabilityService](../backend/src/main/java/com/mediway/backend/scheduling/DoctorAvailabilityService.java), [AppointmentDtos](../backend/src/main/java/com/mediway/backend/scheduling/AppointmentDtos.java) | Doctor availability, discrete slots in clinic timezone, doctor `FOR UPDATE` + conditional slot reservation, atomic rescheduling, state machine, scoped `Idempotency-Key`, `409` slot conflict refresh |
| Audit | [AuditController](../backend/src/main/java/com/mediway/backend/audit/AuditController.java), [AuditService](../backend/src/main/java/com/mediway/backend/audit/AuditService.java) | Admin-only `/api/v1/admin/audit-events`, non-clinical/non-secret event logging |
| Clinical records | [MedicalRecordController](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordController.java), [MedicalRecordService](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordService.java), [MedicalRecordDtos](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordDtos.java) | Appointment-linked records, immutable `medical_record_revisions` history, soft-void, plain/structured prescriptions |
| Billing & Receipts | [BillingController](../backend/src/main/java/com/mediway/backend/billing/BillingController.java), [AdminBillingController](../backend/src/main/java/com/mediway/backend/billing/AdminBillingController.java), [BillingService](../backend/src/main/java/com/mediway/backend/billing/BillingService.java), [BillingTransactionCoordinator](../backend/src/main/java/com/mediway/backend/billing/BillingTransactionCoordinator.java), [PayPalSandboxGateway](../backend/src/main/java/com/mediway/backend/billing/PayPalSandboxGateway.java), [ReceiptService](../backend/src/main/java/com/mediway/backend/billing/ReceiptService.java) | Server-priced `500.00 USD`, dev/test-only visible simulation, verified sandbox gateway, idempotent execution, two-phase capture/receipt reconciliation |
| Reporting | [ReportingController](../backend/src/main/java/com/mediway/backend/reporting/ReportingController.java), [ReportingService](../backend/src/main/java/com/mediway/backend/reporting/ReportingService.java) | Admin-only dashboard stats via JPQL aggregate queries, real CSV and iText PDF summaries |
| Migrations | [V1__phase2_baseline.sql](../backend/src/main/resources/db/migration/V1__phase2_baseline.sql), [V2__constraints_and_indexes.sql](../backend/src/main/resources/db/migration/V2__constraints_and_indexes.sql), [V3__scheduling_slots_and_idempotency.sql](../backend/src/main/resources/db/migration/V3__scheduling_slots_and_idempotency.sql), [V4__phase5_clinical_audit_and_billing_reconciliation.sql](../backend/src/main/resources/db/migration/V4__phase5_clinical_audit_and_billing_reconciliation.sql) | Flyway versioned schema through V4 and `ddl-auto=validate` |
| Frontend session & UI | [api.js](../frontend/src/api/api.js), [AuthContext.jsx](../frontend/src/context/AuthContext.jsx), [ProtectedRoute.jsx](../frontend/src/components/ProtectedRoute.jsx), [AdminDashboard.jsx](../frontend/src/pages/AdminDashboard.jsx) | Session restore, CSRF, Axios/fetch adapters, JSON body status updates |

Legacy controllers (`SimpleAuthController`, `SimpleAppointmentController`, `SimpleMedicalRecordController`, `MedicalRecordController`, `PatientController`, `DoctorController`, `AdminController`, `SimpleProfileController`, `SimplePayPalController`, `ReceiptController`, `SimpleReportsController`, `ReportController`) and `BillingOwnership` remain annotated with the inactive `legacy-controller-tests` profile (or superseded) so standalone unit tests keep passing without exposing insecure routes. Never enable `legacy-controller-tests` on a running app.

## Identity and access invariants

- `Account` is the login identity. `AccountPrincipal.accountId()` is the `accounts.id` key; `profileId()` refers to `users.id` (for `PATIENT`) or `doctors.id` (for `DOCTOR`), and is `null` for `ADMIN`. Their numeric values can overlap across tables and must never be interchanged. Because `profile_id` is polymorphic, it is enforced by `AccountService` invariants rather than a single SQL foreign key.
- Registration creates only patient accounts. The first admin is provisioned explicitly into an empty account table via `AdminBootstrap`; admins can provision doctors/admins.
- Authentication persists in a server session via `HttpOnly` cookie. React fetches `/auth/csrf` and sends `X-CSRF-TOKEN` on mutations.
- `AccessPolicy` considers a doctor linked to a patient when at least one **non-cancelled** appointment exists.
- `BillingService` and `ReceiptService` derive the patient identity strictly from `AccountPrincipal` and enforce a server-side consultation fee (`500.00`).

## Data and integrity

- Flyway owns schema evolution (`V1__phase2_baseline.sql`, `V2__constraints_and_indexes.sql`, `V3__scheduling_slots_and_idempotency.sql`), with `spring.flyway.baseline-on-migrate=true` (`baseline-version=1`) and Hibernate `ddl-auto=validate` in both `application.properties` and `application-test.properties`.
- `V2` adds query indexes across `accounts`, `appointments`, `medical_records`, `payments`, and `receipts`, enforces `UNIQUE (payment_id)` on `receipts`, and adds foreign keys across patient/doctor/appointment/payment/receipt links.
- `V3` adds `doctor_availability`, `appointment_slots`, `booking_idempotency_keys`, and `appointments.active_slot_id` (`UNIQUE (active_slot_id)`) so cancelled bookings keep history while releasing shared slots atomically.
- Existing clean Phase 2/3 schemas adopt Flyway migrations automatically on startup. If an older pre-Phase-2 schema contains orphaned IDs, clean or archive them before running `V2`/`V3`.
- Clinical audit/correction history and billing reconciliation (`Phase 5`), and frontend bundle splitting (`Phase 6`) remain upcoming phases.

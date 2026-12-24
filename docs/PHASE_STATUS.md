# Phase status and evidence

Snapshot: **2026-12-25**, updated after Phase 3 implementation and local verification. Check `git status` and rerun checks before relying on this snapshot in a new session.

Status vocabulary: **Implemented** = code is present. **Locally verified** = the specified check was reported as run at the snapshot. **Pending** = evidence or work remains. A phase is ready to close only when its roadmap exit criteria have evidence and remaining gaps are explicitly recorded.

## Phase 1 — local setup, testing, CI

**Status: implemented; locally verified (except hosted CI / Docker).** Native Java/Node/MySQL setup, optional Docker files, frontend CI, backend CI, environment examples, and portable launcher are present.

- Prior local evidence: frontend lint/build and backend Maven verification passed.
- Pending: a fresh-machine checkout/setup, hosted GitHub Actions run inspection, and Docker Compose verification. Credential rotation for previously exposed tokens remains unconfirmed.

## Phase 2 — authentication and authorization

**Status: implemented and locally verified (committed as `3a57f78` and pushed to `personal/main`).** Clean `accounts` credentials, BCrypt, server sessions, CSRF protection, role-based routes, account/profile mapping, appointment/record/billing ownership checks, frontend session integration, and legacy route isolation are present.

## Phase 3 — modularize Spring Boot core and versioned migrations

**Status: implemented and locally verified for the scenarios below.**

- **Domain modularization:** Organized active backend code into `identity`, `scheduling`, `clinical`, `billing`, and `reporting` capability packages (plus cross-cutting `security` and `config`) within one Spring Boot application. Superseded legacy billing/reporting controllers (`SimplePayPalController`, `ReceiptController`, `SimpleReportsController`, `ReportController`) are isolated under the inactive `legacy-controller-tests` profile.
- **Services, DTOs & `/api/v1`:** Moved business logic out of controllers into `@Transactional` application services (`IdentityDirectoryService`, `PatientProfileService`, `AppointmentService`, `MedicalRecordService`, `BillingService`, `ReceiptService`, `ReportingService`). Standardized request/response DTOs and validation, added `/api/v1/**` canonical paths alongside existing frontend paths, added paginated `/paged` endpoints with `VIA_DTO` serialization, and enabled OpenAPI at `/v3/api-docs` ([OpenApiConfig](../backend/src/main/java/com/mediway/backend/config/OpenApiConfig.java)).
- **Query & bug fixes:** Replaced `findAll().stream().filter(...)` scans and N+1 loops with targeted queries (`findPatientsTreatedByDoctor`, `findByAppointmentIdInAndStatus`, `findByPaypalPaymentId`, `existsByRoleAndProfileIdAndEnabledTrue`) and JPQL aggregates in `ReportingService`. Fixed [AdminDashboard.jsx](../frontend/src/pages/AdminDashboard.jsx) sending query params instead of a JSON body on appointment status updates.
- **Flyway & schema validation:** Added [V1__phase2_baseline.sql](../backend/src/main/resources/db/migration/V1__phase2_baseline.sql) and [V2__constraints_and_indexes.sql](../backend/src/main/resources/db/migration/V2__constraints_and_indexes.sql) with indexes and foreign keys, `baseline-on-migrate=true` (`baseline-version=1`), and `spring.jpa.hibernate.ddl-auto=validate` in both `application.properties` and `application-test.properties`.
- **Local evidence recorded 2026-12-25:**
  - `mvnw.cmd -Pmysql-test clean verify`: **500 tests run, 0 failures, 0 errors, 0 skips** (`BUILD SUCCESS`, JAR repackaged, MySQL 8.0.40, Java 21 targeting Java 17). Includes Flyway V1+V2 fresh-schema migration + `ddl-auto=validate`, `SecurityFlowMySqlTest` (3/3 covering `/api/v1`, pagination, reporting, admin status JSON, OpenAPI `/v3/api-docs`, and security isolation), `Phase3ModularServicesTest` (5/5), and all historical unit tests.
  - `npm run lint` and `npm run build` (frontend): passed (exit code 0, with the existing large-bundle warning).
- **Pending / caveats:**
  - Upgrading an existing non-empty `mediway_dev2` schema via `baseline-on-migrate=true` is designed and configured, but was not executed against an existing populated dev DB during this session.
  - Hosted GitHub Actions CI run and live browser smoke check after the `AdminDashboard.jsx` status fix were not executed in this session.
  - Thread-local `SecurityContextHolder` cleanup was added to `JwtAuthenticationFilterTest` (`@AfterEach`) and `SecurityFlowMySqlTest` after diagnosing test-order leakage.

## Phase 4 — make appointment scheduling correct

**Status: implemented and locally verified for the scenarios below.**

- **Clinic timezone, doctor availability & discrete slots:** Added Flyway migration [V3__scheduling_slots_and_idempotency.sql](../backend/src/main/resources/db/migration/V3__scheduling_slots_and_idempotency.sql) defining `doctor_availability`, `appointment_slots` (with optimistic `version` and `UNIQUE (doctor_id, slot_start)`), `booking_idempotency_keys`, and `appointments` slot/history columns (`slot_id`, nullable `active_slot_id` with `UNIQUE (active_slot_id)`, `slot_duration_minutes`, `cancellation_reason`, `updated_at`). Configured `clinicClock` (`app.scheduling.clinic-timezone`, default `UTC`) in [SchedulingConfig](../backend/src/main/java/com/mediway/backend/scheduling/SchedulingConfig.java) and implemented [DoctorAvailabilityService](../backend/src/main/java/com/mediway/backend/scheduling/DoctorAvailabilityService.java) for default Mon–Fri `09:00`–`17:00` (`30` min) rules plus doctor/admin-managed custom schedules (`15/20/30/45/60` min) and `GET /appointments/slots`, `GET /doctors/{id}/slots`, `GET/PUT /doctors/{id}/availability` (plus `/api/v1` equivalents).
- **Atomic reservation, rescheduling, cancellation & state machine:** Updated [AppointmentService](../backend/src/main/java/com/mediway/backend/scheduling/AppointmentService.java) and [AppointmentController](../backend/src/main/java/com/mediway/backend/scheduling/AppointmentController.java) to lock the target doctor row (`findByIdForUpdate`), validate date/time syntax, slot grid alignment, future clinic timestamp, and active schedule rules, and perform conditional `UPDATE appointment_slots SET status = 'RESERVED', version = version + 1 ... WHERE id = :slotId AND status = 'AVAILABLE'`. Cancellation preserves appointment rows (`CANCELLED`, `active_slot_id = NULL`, `cancellation_reason`) while releasing `appointment_slots` back to `AVAILABLE`. Atomic rescheduling (`PUT /appointments/{id}/reschedule` and `/api/v1/appointments/{id}/reschedule`) reserves the new slot before releasing the previous slot and rolls back cleanly on conflict. Enforced valid state transitions (`SCHEDULED -> COMPLETED/CANCELLED`, rejecting transitions out of `COMPLETED`/`CANCELLED`).
- **Scoped idempotency & `409 Conflict` feedback:** Supported scoped `Idempotency-Key` headers / payload fields keyed by `(actor_account_id, scope, idempotency_key)` with SHA-256 request hashes, returning the original booking/reschedule on exact retries and `409 Conflict` on mismatched payload reuse. Added [SchedulingConflictException](../backend/src/main/java/com/mediway/backend/scheduling/SchedulingConflictException.java) mapped to HTTP `409` in [SecurityErrors](../backend/src/main/java/com/mediway/backend/security/SecurityErrors.java) (including refreshed `availableSlots`), allowed `Idempotency-Key` in CORS ([SimpleSecurityConfig](../backend/src/main/java/com/mediway/backend/config/SimpleSecurityConfig.java)), and updated [BookAppointment.jsx](../frontend/src/pages/BookAppointment.jsx), [Appointments.jsx](../frontend/src/pages/Appointments.jsx), [DoctorDashboard.jsx](../frontend/src/pages/DoctorDashboard.jsx), and [endpoints.js](../frontend/src/api/endpoints.js).
- **Local evidence recorded 2026-12-25:**
  - `mvnw.cmd -Pmysql-test clean verify`: **505 tests run, 0 failures, 0 errors, 0 skips** (`BUILD SUCCESS`, JAR repackaged, MySQL 8.0.40, Java 21 targeting Java 17). Includes Flyway `V1`–`V3` migration + `ddl-auto=validate`, [Phase4SchedulingUnitTest](../backend/src/test/java/com/mediway/backend/scheduling/Phase4SchedulingUnitTest.java) (`3/3`), and [Phase4SchedulingMySqlTest](../backend/src/test/java/com/mediway/backend/scheduling/Phase4SchedulingMySqlTest.java) (`2/2` over real HTTP + MySQL: 8 simultaneous contenders yielding 1 reservation + 7 `409`s, cancel release + history preservation, failed vs successful atomic reschedule, sequential & 4-thread parallel idempotency replay, key conflict, custom schedule validation, and state machine rejections).
  - `npm run lint` and `npm run build` (frontend): passed (`exit code 0`, 3,760 modules built, existing chunk-size warning remains).
- **Pending / caveats:**
  - Live interactive browser click-through of `BookAppointment.jsx`, reschedule modal in `Appointments.jsx`, and schedule manager in `DoctorDashboard.jsx` against running MySQL + backend was not executed in this session (verified via Vite lint/build and backend HTTP concurrency tests).
  - Hosted GitHub Actions CI run and baseline upgrade against a populated pre-existing non-test `mediway_dev2` schema were not run in this session.

## Phase 5 — complete one clinical and billing workflow

**Status: implemented and locally verified for the scenarios below.**

- **Clinical linkage & immutable correction history:** Added Flyway [V4__phase5_clinical_audit_and_billing_reconciliation.sql](../backend/src/main/resources/db/migration/V4__phase5_clinical_audit_and_billing_reconciliation.sql), [MedicalRecordRevision](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordRevision.java), and [MedicalRecordRevisionRepository](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordRevisionRepository.java). Updated [MedicalRecordService](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordService.java) and [MedicalRecordController](../backend/src/main/java/com/mediway/backend/clinical/MedicalRecordController.java) so records link to patient, doctor, and non-cancelled appointments (`/medical-records/appointment/{appointmentId}`), every create/correction/soft-void appends an immutable snapshot revision (`CREATED`, `CORRECTED`, `VOIDED` via `GET /medical-records/{id}/history`) instead of silently overwriting or deleting history, and prescriptions remain plain/structured text.
- **Non-clinical operational audit trail:** Added `audit_events`, [AuditEvent](../backend/src/main/java/com/mediway/backend/audit/AuditEvent.java), [AuditService](../backend/src/main/java/com/mediway/backend/audit/AuditService.java), and admin-only [AuditController](../backend/src/main/java/com/mediway/backend/audit/AuditController.java) (`/api/v1/admin/audit-events`), logging sensitive clinical and billing events with non-clinical metadata only (no diagnosis/prescription text, credentials, or tokens).
- **Server-priced decimal currency, strict simulation gating & provider reconciliation:** Added `Payment.currency` (`USD`), `providerMode` (`SIMULATED` vs `PAYPAL_SANDBOX`), `providerConfirmed`, `reconciliationStatus`, and `uk_payments_completed_appointment` in [Payment](../backend/src/main/java/com/mediway/backend/entity/Payment.java) and [Receipt](../backend/src/main/java/com/mediway/backend/entity/Receipt.java). Extracted [PaymentGateway](../backend/src/main/java/com/mediway/backend/billing/PaymentGateway.java) / [PayPalSandboxGateway](../backend/src/main/java/com/mediway/backend/billing/PayPalSandboxGateway.java), [BillingIntegrationException](../backend/src/main/java/com/mediway/backend/billing/BillingIntegrationException.java) (`502 Bad Gateway`), and [BillingTransactionCoordinator](../backend/src/main/java/com/mediway/backend/billing/BillingTransactionCoordinator.java) so remote provider execution runs outside local DB transactions, integration failures never fall back to fake simulated success, deployed profiles (`prod`/`production`/`staging`/`deployed`) disable simulation, duplicate `execute` / `execute-token` callbacks remain idempotent, and `PROVIDER_CAPTURED_LOCAL_PENDING` payments reconcile via `POST /api/v1/payments/{id}/reconcile` and `/api/v1/admin/payments/reconcile` without recharging the provider. Visibly flagged simulated receipts in PDF generation ([ReceiptService](../backend/src/main/java/com/mediway/backend/billing/ReceiptService.java)) and updated [Payments.jsx](../frontend/src/pages/Payments.jsx), [PaymentSuccess.jsx](../frontend/src/pages/PaymentSuccess.jsx), and [DoctorDashboard.jsx](../frontend/src/pages/DoctorDashboard.jsx).
- **Local evidence recorded 2026-12-25:**
  - `mvnw.cmd -Pmysql-test clean verify`: **509 tests run, 0 failures, 0 errors, 0 skips** (`BUILD SUCCESS`, JAR repackaged, MySQL 8.0.40, Java 21 targeting Java 17). Includes Flyway `V1`–`V4` + `ddl-auto=validate`, [Phase5WorkflowUnitTest](../backend/src/test/java/com/mediway/backend/billing/Phase5WorkflowUnitTest.java) (`3/3`), and [Phase5WorkflowMySqlTest](../backend/src/test/java/com/mediway/backend/billing/Phase5WorkflowMySqlTest.java) (`1/1` full workflow test over MySQL).
  - `npm run lint` and `npm run build` (frontend): passed (`exit code 0`, 3,760 modules built, existing chunk-size warning remains).
- **Pending / caveats:**
  - Live PayPal Sandbox credential checkout was not executed against PayPal servers (`PayPalSandboxGateway` behavior is verified via mocked gateway failure/reconciliation unit tests + MySQL simulation/reconciliation tests).
  - Hosted GitHub Actions CI run and live interactive browser walkthrough were not executed in this session.

## Phase 6 — next

**Status: not yet implemented.**

- [ ] Standardize loading, empty, error, validation, and conflict states and review mobile/keyboard accessibility.
- [ ] Consolidate API client usage and split large dashboard bundles / lazy-load heavy routes.
- [ ] Add a focused E2E workflow suite and resume-ready setup/demo/ADR documentation.

## Later phases

| Phase | State | Core objective |
| --- | --- | --- |
| 6 | Planned | Frontend UX/TypeScript/code-splitting polish, E2E suite, deployment & resume release |
| 7 | Planned | Go notification service, independent contract and lifecycle |
| 8 | Planned | Durable event delivery, transactional outbox, RabbitMQ, retries and deduplication |
| 9 | Planned | OpenTelemetry tracing, metrics, load testing and measured performance |
| 10 | Optional | Bounded Rust learning component |
| Python OCR | On hold | Do not implement until the user resumes it |

## Update template

When a phase changes, add: **date and commit/worktree context; scope; implemented files; exact checks and results; checks not run; remaining risks; next action**. Distinguish a local smoke test from CI, deployment, load testing, and real-provider verification.

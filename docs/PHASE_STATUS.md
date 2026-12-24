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

## Phase 4 — next

**Status: not yet implemented.**

- [ ] Model doctor availability, discrete appointment slots, duration, and clinic timezone.
- [ ] Enforce valid dates, availability, and allowed appointment state transitions in `AppointmentService`.
- [ ] Implement database-backed atomic slot reservation within a transaction (preventing double-booking), safe cancellation slot release, and atomic rescheduling.
- [ ] Add idempotency key / duplicate-submission protection and clear `409 Conflict` responses for the UI.
- [ ] Write a true MySQL concurrency integration test proving simultaneous booking requests for one slot yield exactly one active reservation.

## Later phases

| Phase | State | Core objective |
| --- | --- | --- |
| 5 | Planned | Clinical correction/audit history and reliable sandbox payment/receipt reconciliation |
| 6 | Planned | Frontend UX/TypeScript/code-splitting polish, E2E suite, deployment & resume release |
| 7 | Planned | Go notification service, independent contract and lifecycle |
| 8 | Planned | Durable event delivery, transactional outbox, RabbitMQ, retries and deduplication |
| 9 | Planned | OpenTelemetry tracing, metrics, load testing and measured performance |
| 10 | Optional | Bounded Rust learning component |
| Python OCR | On hold | Do not implement until the user resumes it |

## Update template

When a phase changes, add: **date and commit/worktree context; scope; implemented files; exact checks and results; checks not run; remaining risks; next action**. Distinguish a local smoke test from CI, deployment, load testing, and real-provider verification.

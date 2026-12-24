# MediNexus resume project roadmap

## Direction and priorities

Keep Spring Boot as the system of record for identity, scheduling, clinical records, and billing. Keep React and MySQL. Build a reliable, demonstrable application before introducing distributed components.

Two zones define the priority:

- **Zone A — required foundation (phases 1–6):** complete this to present a credible Java/Spring Boot project.
- **Zone B — subsequent extensions (phases 7–10):** add Go first to explore microservices, then distributed reliability and operations. Rust is optional and last.

**Python OCR is on hold.** It is outside both zones and is not a prerequisite for any release. Text prescriptions remain supported.

This plan is based on the previous review of the local checkout, not a fresh verification of the remote repository. Existing functionality is a starting point, not evidence that each acceptance criterion already passes. Effort varies with available study time; use the exit criteria to advance rather than calendar deadlines.

## Priority overview

| Phase | Deliverable | Priority | Dependency |
| --- | --- | --- | --- |
| 1 | Reproducible development and verification baseline | Required | None |
| 2 | Secure identity and record access | Required; highest product risk | 1 |
| 3 | Clear Spring Boot modules and controlled database changes | Required | 2 |
| 4 | Correct appointment scheduling | Required; flagship backend feature | 3 |
| 5 | Consistent records and trustworthy sandbox billing | Required | 4 |
| 6 | Usable frontend, deployment, and portfolio release | Required | 1–5 |
| 7 | Independent Go notification service | First extension | 6 |
| 8 | Durable asynchronous integration and failure handling | Required before presenting notifications as reliable | 7 |
| 9 | Distributed visibility and measured performance | Next extension | 8 |
| 10 | Small Rust experiment with an explicit purpose | Optional; lowest priority | 9 |

Tests, documentation, and small commits accompany every phase. Phase 6 packages that evidence; it does not introduce testing for the first time.

## Zone A — required foundation

### Phase 1 — establish a reproducible baseline

**Outcome:** another developer can clone, configure, run, and verify the existing application.

Build and fix:

- Inventory the real endpoints and user journeys. Label working, partial, simulated, and planned behavior.
- Document runtime prerequisites and use a Node runtime compatible with the pinned Vite version.
- Fix the frontend Docker build so build tools are installed in the build stage.
- Resolve the missing Compose initialization script, health endpoint configuration, frontend API URL configuration, and hardcoded development URLs.
- Provide `.env.example` files containing placeholders and document build-time versus runtime configuration.
- Remove credentials embedded in Git remote URLs and revoke/rotate the exposed token. Keep secrets out of source and logs.
- Add an isolated test configuration so tests do not initialize or modify a developer's normal database.
- Resolve the local JVM/Mockito instrumentation issue and record fresh backend test results.
- Fix lint errors; run backend tests and frontend lint/build in CI.
- Use synthetic demo accounts and data. Correct README claims that are not backed by implementation or generated results.

Learn:

- Maven lifecycle, dependency scopes, npm scripts and lockfiles.
- Docker build stages, networks, volumes, readiness checks, and configuration injection.
- CI jobs, environment isolation, logs, and the difference between compilation and successful tests.

Exit criteria:

- A fresh checkout starts through documented commands.
- CI produces real test results and passes frontend lint/build.
- A feature inventory and known-limitations list match the code.

Portfolio evidence: a short setup guide and a reproducible baseline CI run.

### Phase 2 — secure identity and access

**Outcome:** identity comes from server-verified authentication and access follows explicit rules.

Build and fix:

- Replace placeholder tokens and direct password comparisons using established Spring Security components and password hashing.
- Choose and document a browser session approach: server sessions or access/refresh tokens. Configure logout, expiry, CSRF, and cookie/token handling consistently with that choice.
- Require authentication by default; explicitly allow only intended public endpoints.
- Remove `X-User-Id` as an authority for the caller's identity and remove default user ID fallbacks.
- Use one identity model with doctor/admin profiles rather than unrelated login implementations that can disagree about identity.
- Restrict public registration to patients; provision doctor/admin accounts through an authorized workflow.
- Define a permission matrix: patients access their own data; doctors access patients according to an explicit assignment/care rule; administrators receive only the access their operational tasks require.
- Use response DTOs that exclude credentials and internal fields. Validate request DTOs and apply consistent error handling.
- Add frontend role-aware navigation as a usability feature alongside backend enforcement.

Learn:

- Authentication versus authorization; role checks versus record ownership.
- Spring Security filter chains, security context, principals, and method security.
- Password storage, session lifecycle, CORS/CSRF, DTOs, and Bean Validation.

Exit criteria:

- Missing or expired credentials receive 401; authenticated but disallowed access receives 403 or a deliberate non-disclosing response.
- Integration tests exercise the actual security configuration and prove patient isolation, doctor access rules, and restricted administration.
- Credentials never appear in API responses.

Portfolio evidence: a permission matrix and security integration tests.

### Phase 3 — organize the Spring Boot core and database

**Outcome:** business boundaries and schema evolution are understandable and testable.

Build and fix:

- Organize by business capability: `identity`, `scheduling`, `clinical`, `billing`, and `reporting`.
- Keep controllers focused on HTTP, application services on use cases and transactions, and repositories on persistence.
- Consolidate parallel controller implementations and choose one documented API convention, such as `/api/v1`.
- Standardize identifier types and request/response contracts.
- Introduce Flyway or Liquibase migrations for keys, relationships, indexes, and later changes. Separate synthetic seeding from normal startup.
- Use schema validation outside development rather than automatic schema updates.
- Replace full-table filtering with database queries and pagination. Address per-appointment lookup patterns where measurements or query inspection justify it.
- Publish an OpenAPI description and consistent validation/conflict/not-found errors.

Learn:

- Modular monoliths, dependency injection, cohesion, and encapsulation.
- JPA persistence, transaction boundaries, SQL constraints, joins, indexes, and migrations.
- API contracts, pagination, and compatibility.

Exit criteria:

- A new database and an existing baseline database can both reach the current schema through migrations.
- Main use cases invoke application services rather than keeping business rules in controllers.
- Modules have explicit dependencies and one authoritative implementation per workflow.

Optional support: Spring Modulith can verify module arrangements and support module-focused tests. Choose a version compatible with the project's Spring Boot baseline: [Spring Modulith](https://spring.io/projects/spring-modulith/).

Portfolio evidence: an architecture diagram, schema diagram, and short decision record explaining why the core stays one application.

### Phase 4 — make appointment scheduling correct

**Outcome:** scheduling remains correct under simultaneous requests and repeated submissions.

Build and fix:

- Model doctor availability, discrete appointment slots, duration, and the clinic timezone.
- Enforce valid dates, availability, and allowed state transitions in the backend.
- Reserve a shared slot atomically within a transaction. For example, conditionally change an available slot to reserved and create the appointment in the same transaction.
- Keep booking history while releasing slots correctly on cancellation. Make rescheduling atomic and define conflict responses.
- Make repeated submission safe through a scoped idempotency key or an equivalent explicit request model.
- Return useful conflict responses so the frontend can refresh available slots.
- Test against isolated MySQL, including independent simultaneous requests competing for one slot.

Learn:

- Race conditions, transactions, isolation, database locking, and atomic updates.
- Why optimistic locking on separate newly inserted appointment rows does not protect one shared slot.
- Idempotency, state machines, time representation, and meaningful integration testing.

Exit criteria:

- Several simultaneous requests for one slot create exactly one active reservation.
- Cancellation makes the slot bookable; a failed reschedule preserves the original booking.
- Retried submissions do not create duplicate appointments.
- Invalid and disallowed state changes are rejected consistently.

Portfolio evidence: a repeatable concurrency test and a brief explanation of the database invariant it protects.

### Phase 5 — complete one clinical and billing workflow

**Outcome:** one patient journey works through consultation, records, sandbox payment, and receipt.

Build and fix:

- Link clinical records to the patient, clinician, and relevant appointment.
- Define who can create, view, and correct records; preserve correction history instead of silently overwriting clinical history.
- Keep prescriptions as structured or plain text; no OCR in this phase.
- Add an audit trail for sensitive actions without putting clinical content or credentials into operational logs.
- Calculate consultation charges server-side using decimal money values and an explicit currency.
- Keep simulated payments clearly confined to the development profile; integration failures must not silently become successful simulated payments in a deployed environment.
- Verify sandbox provider outcomes server-side. Make duplicate callbacks and execution requests safe.
- Ensure payment completion and local receipt creation remain consistent; retain a retry/reconciliation path for provider success followed by local failure.

Learn:

- Business invariants, audit history, data minimization, and access policy.
- External API timeouts, idempotency, payment state machines, and reconciliation.
- Why a remote provider call and a local database transaction do not form one atomic transaction.

Exit criteria:

- The authorized doctor records a consultation and the patient can read the permitted result.
- Editing an amount in a browser request does not change the server-calculated charge.
- Repeating a provider callback does not create another completed payment or receipt.
- A simulated payment is visibly identified and cannot be mistaken for provider-confirmed payment.

Scope limit: one sandbox provider and one happy-path consultation flow. Insurance, prescribing integrations, and real clinical deployment are outside this milestone.

Portfolio evidence: a workflow demo plus retry, failure, and authorization tests.

### Phase 6 — ship the first resume release

**Outcome:** a reviewer can use and understand the project without assistance.

Build and fix:

- Prioritize patient booking/history, clinician daily schedule/record entry, and essential admin operations.
- Standardize loading, empty, error, validation, and conflict states; check keyboard access and mobile layouts.
- Use the shared API client everywhere and introduce TypeScript incrementally at API boundaries and important forms.
- Break large dashboards into smaller components and lazy-load heavy routes.
- Add a small end-to-end suite covering the primary patient and doctor journeys; retain backend integration tests for business invariants.
- Deploy a synthetic-data demo with HTTPS, externalized secrets, health checks, structured logs, and a documented database backup/restore procedure.
- Document a release process, migration procedure, and application rollback compatibility.
- Publish accurate setup instructions, screenshots, a short demo video, API documentation, known limitations, and architecture decisions.
- Clearly describe your individual contributions and the inherited/team baseline.

Learn:

- React component boundaries, server state, typed API contracts, accessible forms, and browser tests.
- Release configuration, deployment, operational checks, schema compatibility, and evidence-based technical writing.

Exit criteria:

- The demo supports a complete patient-to-clinician journey using synthetic data.
- CI gates relevant checks and the documented deployment works.
- README claims are supported by code, fresh reports, or reproducible measurements.

**Resume milestone 1:** this is sufficient for a credible Java/Spring Boot project. Begin presenting it while developing Zone B.

## Zone B — subsequent extensions, ordered by priority

### Phase 7 — build the first Go service

**Outcome:** one small independently runnable service teaches service boundaries without moving the transactional core out of Java.

Build:

- Implement appointment confirmation/cancellation notifications in Go. Start with one channel using a local mail sink or sandbox provider.
- Give the service a versioned internal API, health endpoint, validated configuration, request limits, timeouts, and graceful shutdown.
- Define an explicit contract containing a notification ID, event type, appointment reference, recipient information needed for delivery, and correlation ID. Exclude clinical content.
- Give Go ownership of delivery attempts/status and its own database or separately credentialed schema. It must not query or update Spring's business tables.
- Add unit tests, service integration tests, and a separate image/build job.
- Initially call it through a Java notification adapter for local contract learning. Treat this as an experimental integration until phase 8; booking correctness must not depend on a successful email request.

Learn:

- Go modules, structs, interfaces, error handling, HTTP handlers, and tests.
- Goroutines, bounded concurrency, context cancellation, timeouts, and shutdown.
- Service ownership, authenticated internal APIs, contract compatibility, and network failure.

Exit criteria:

- Go can start, test, and deploy independently.
- It can deliver one synthetic confirmation and report delivery state.
- Java and Go validate the same contract; an unavailable notification service cannot invalidate a committed booking.

Learning references: [A Tour of Go](https://go.dev/tour/) and [Effective Go](https://go.dev/doc/effective_go).

### Phase 8 — make notifications durable and asynchronous

**Outcome:** committed notification work survives temporary outages and consumer restarts.

Build:

- Add one broker; RabbitMQ is a reasonable task-queue choice for this scope. Do not introduce multiple brokers.
- Write `AppointmentBooked` or `AppointmentCancelled` outbox rows in the same database transaction as the business change.
- Implement an outbox dispatcher with durable publication, broker confirmation, retry, and safe claim/recovery behavior.
- Have Go consume events with bounded workers, durable delivery state, acknowledgements after durable handling, bounded retries/backoff, and a dead-letter path.
- Persist deduplication identifiers. Expect redelivery, including when a dispatcher publishes and crashes before marking an outbox row sent.
- Handle provider ambiguity honestly: use a stable provider idempotency key where supported. Otherwise document the duplicate-delivery window after provider success but before local persistence; do not claim exactly-once email delivery.
- Add reminders only after confirmations work reliably. Store due times durably and recheck cancellation/rescheduling before sending; do not depend on in-memory sleeps.

Learn:

- The database/message dual-write problem and transactional outbox.
- At-least-once delivery, acknowledgements, deduplication, retry policies, dead-letter handling, and eventual consistency.
- Why durable queues and local deduplication alone do not guarantee exactly-once external side effects.

Exit criteria:

- Stop the broker, book an appointment, restart the broker: pending work is eventually processed.
- Restart Go during handling: work is recovered according to the documented delivery guarantee.
- Duplicate events and repeated provider requests follow the intended deduplication/idempotency behavior.
- Failed events are inspectable and replayable through a controlled procedure.
- Cancelled or rescheduled appointments do not produce stale reminders in the tested scenarios.

**Resume milestone 2:** describe this as a Spring Boot core with an event-driven Go notification service. Explain the exact delivery guarantees and remaining failure windows.

### Phase 9 — observe failures and measure performance

**Outcome:** you can trace one distributed operation and support performance claims with measurements.

Build:

- Propagate correlation/trace context across Java, outbox publication, the broker, and Go.
- Track API latency/errors, queue depth, oldest unsent outbox age, retry counts, and delivery latency.
- Use OpenTelemetry traces and a small metrics dashboard; avoid recording patient details in telemetry.
- Load-test appointment contention and ordinary paginated reads separately. Record environment, dataset, concurrency, throughput, latency percentiles, and errors.
- Optimize observed bottlenecks: queries, indexes, pagination, connection pools, or bounded worker concurrency.
- Add caching only for a measured use case with a defined invalidation policy. Keep MySQL authoritative for booking reservations.
- Write an outage/recovery runbook and demonstrate it.

Learn:

- Logs, metrics, traces, context propagation, percentiles, throughput, and queue lag.
- Profiling, query plans, backpressure, capacity limits, and reproducible benchmarking.

Exit criteria:

- A reviewer can follow booking-to-notification processing and diagnose a deliberate failure.
- Any performance claim includes a repeatable command, workload, and environment description.

Reference: OpenTelemetry describes traces, metrics, and logs as complementary observability signals: [OpenTelemetry signals](https://opentelemetry.io/docs/concepts/signals/).

### Phase 10 — explore Rust only if it serves your learning goal

**Outcome:** learn Rust through a bounded component after gaining real microservice experience with Go.

Choose one:

- Build a synthetic-data generation/validation CLI; this is the smallest operational commitment.
- Build a worker that turns synthetic reporting snapshots into downloadable CSV exports. Spring owns authorization and job metadata; the worker owns processing and its outputs.

Keep the experiment small and benchmark it before making performance claims. Reuse service-contract, configuration, test, and operational practices learned earlier. A Rust component is optional; one excellent Go service already demonstrates polyglot development.

Learn:

- Ownership, borrowing, `Result`, `Option`, traits, Cargo, serialization, and testing.
- Async runtimes only if the chosen job actually needs asynchronous I/O.

Exit criteria:

- The component has tests, a reproducible build, a clear contract, and a documented reason to exist.
- You can explain its tradeoffs compared with the Java/Go alternative.

Reference: [The Rust Programming Language](https://doc.rust-lang.org/book/).

## Architecture after phase 8

```text
React -> Spring Boot -> Core MySQL
              |
              +-> Outbox (same transaction as booking)
                        |
                   Java dispatcher
                        |
                    RabbitMQ
                        |
                  Go notifications -> Sandbox mail provider
                        |
                  Go-owned delivery store
```

Spring owns business decisions. Go owns notification processing. Notification failure is visible and recoverable without making an already committed appointment disappear.

## Parked work and scope controls

- Python OCR stays parked until explicitly selected as a future goal. Its eventual scope would be document upload, extraction, and human review, not automatic clinical decisions.
- Keep Kubernetes, service discovery, a gateway fleet, service mesh, event sourcing, additional databases, and a full hospital ERP outside this roadmap unless a concrete need appears.
- Keep MySQL; changing databases is not necessary to demonstrate engineering skill.
- Add one unfamiliar major technology at a time.
- Keep a short decision record per significant architectural change: problem, alternatives, choice, tradeoff, and evidence.
- Do not describe a demo as clinically ready or compliant based on these phases alone.

## Suggested immediate backlog

1. Establish isolated tests and capture a trustworthy baseline.
2. Fix lint, Docker/runtime configuration, and frontend CI checks.
3. Remove prototype authentication and client-controlled identity.
4. Prove patient/doctor/admin access rules through integration tests.
5. Standardize API contracts and introduce migrations.
6. Implement atomic slot reservation and a real concurrency test.

At each release, describe only what is implemented and measured. Record your personal contributions separately from the inherited baseline. Aim for a small number of thoroughly demonstrated engineering decisions rather than a long technology list.

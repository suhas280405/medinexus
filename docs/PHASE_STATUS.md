# Phase status and evidence

Snapshot: **2026-12-24**, based on the local working tree and reports from the immediately preceding implementation session. This file is a starting point; rerun relevant checks and inspect source for the current task. Git HEAD at the snapshot was `f6ff5d6`, and Phase 1/2 changes were uncommitted/untracked. Historical reports cannot establish the state of a future checkout.

Status vocabulary: **Implemented** = code is present. **Locally verified** = the specified check was reported as run at the snapshot. **Pending** = evidence or work remains. A phase is ready to close only when its roadmap exit criteria have evidence and remaining gaps are explicitly recorded.

## Phase 1 — local setup, testing, CI

**Status: implemented; partially verified.** Native Java/Node/MySQL setup, optional Docker files, frontend CI, backend CI, environment examples, and a portable Windows launcher are present. Automatic SQL seeding is disabled. Mockito runs as a startup agent for the local JDK.

- Prior local evidence: frontend lint/build passed; backend Maven verification and JAR packaging passed as part of the later Phase 2 run. The local MySQL service and isolated test schema worked in that session.
- Pending: a genuinely fresh checkout/setup, hosted GitHub Actions execution, and Docker build/Compose behavior were not verified. No coverage percentage has been independently established. Credential rotation was requested but not confirmed.
- References: [Phase 1 notes](PHASE1_SETUP.md), [README setup](../readme.md), [runbook](DEVELOPMENT_RUNBOOK.md).

## Phase 2 — authentication and authorization

**Status: implemented and locally verified for the scenarios below; review before treating as production-ready.** Clean `accounts` credentials, BCrypt, server sessions, CSRF protection, role-based routes, account/profile mapping, appointment and record ownership checks, frontend session integration, and legacy route retirement are present. The `legacy-controller-tests` profile is not safe for application use.

- Local evidence recorded 2026-12-24: `mvnw.cmd -Pmysql-test verify` completed with **495 tests, 0 failures/errors/skips**, MySQL 8.0.40, JDK 21 compiling for Java 17. This number includes historical tests; it is not a coverage or quality metric. `npm run lint` and `npm run build` passed, with a large-bundle warning.
- The MySQL MockMvc flow in [SecurityFlowMySqlTest.java](../backend/src/test/java/com/mediway/backend/account/SecurityFlowMySqlTest.java) exercises registration/login, CSRF, role restrictions, patient/doctor isolation, forged identity headers, legacy routes, session revocation, simulated payment and receipt ownership. Its `@Tag("mysql")` means the default database-free suite excludes it.
- Browser smoke checks from the prior session covered admin bootstrap/login and doctor provisioning; patient registration, login and appointment booking; doctor record creation; patient record viewing; reload/logout; a forged local-storage role; password change and old-password rejection. They used temporary local ports and synthetic data.
- Pending: independent review of authorization and payment boundaries, persistence constraints/migrations, and actual hosted CI results. No real payment-provider or production deployment validation is claimed. Registration rate limiting, password recovery, and production operations are not established by the listed checks.
- Reference: [Phase 2 detailed explanation](PHASE2_AUTH_WORK.md).

## Phase 3 — next

**Status: not yet implemented as a phase.** Begin here unless the user redirects or an urgent defect is discovered.

- [ ] Inventory **active** controllers, endpoints, DTOs, service/repository boundaries, and profile/account IDs. Compare tests and frontend consumers before consolidation.
- [ ] Choose domain package boundaries for identity, scheduling, clinical records, billing, and reporting; keep one Spring Boot application.
- [ ] Move business rules from controllers toward application services incrementally without weakening role, CSRF, or ownership checks.
- [ ] Decide and document ID/relationship semantics. `accounts.profileId` points at different profile tables depending on role; it is not interchangeable with `accountId`.
- [ ] Establish versioned migrations (Flyway or Liquibase) for a fresh schema and a documented, tested existing clean-schema upgrade; preserve old data unless explicitly authorized. Plan uniqueness, foreign keys, indexes, and rollback/compatibility.
- [ ] Replace in-memory full-table filtering with targeted queries/pagination where appropriate; preserve care-relationship authorization in queries and tests.
- [ ] Standardize request/response DTOs, validation, errors, and API contracts. Avoid breaking the React app or published clients without a documented migration.
- [ ] Verify MySQL fresh/upgrade migrations, existing security flow tests, unit tests, frontend lint/build, and key browser journeys. Record results and outstanding limitations here.

## Later phases

| Phase | State | Core objective |
| --- | --- | --- |
| 4 | Planned | Atomic slot reservations, conflicts, cancellation/rescheduling, true concurrency tests |
| 5 | Planned | Clinical history/audit and reliable sandbox payment/receipt behavior |
| 6 | Planned | Usable frontend, documented deployment, polished resume release |
| 7 | Planned | Go notification service, independent contract and lifecycle |
| 8 | Planned | Durable event delivery, outbox, retries and deduplication |
| 9 | Planned | Tracing, metrics, load testing and measured performance |
| 10 | Optional | Bounded Rust learning component |
| Python OCR | On hold | Do not implement until the user resumes it |

The appointment creation implementation currently saves an appointment without an atomic shared-slot invariant. Do not claim that double-booking is prevented. Payment simulation/fallbacks and clinical deletion behavior require further design. No Go or Rust service exists yet.

## Update template

When a phase changes, add: **date and commit/worktree context; scope; implemented files; exact checks and results; checks not run; remaining risks; next action**. Distinguish a local smoke test from CI, deployment, load testing, and real-provider verification.

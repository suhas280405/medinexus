# MediNexus: agent handoff

**Snapshot:** 2026-12-24. This is a map of the local working tree, not a guarantee about a fresh GitHub clone. Confirm current code and `git status` at the start of each session; re-check facts after changes. The Git HEAD at the time of writing was `f6ff5d6` (2026-10-11), while substantial Phase 1/2 code and documentation existed as modified or untracked working-tree files. Do not assume those changes have been committed or pushed. Preserve existing work, including untracked documentation.

## What the owner wants

Build a credible software-engineering resume project around healthcare workflows. **Java and Spring Boot stay the core**; React is the frontend and MySQL is the database. The owner wants to learn as the project evolves, so explain architectural choices and tests in plain language. Work in priority order: dependable core first, then a Go notification service to learn microservices. Rust is optional and later. **Prescription OCR/Python is parked** until the owner chooses to resume it.

Native Windows development is preferred because Docker is not a good fit for the owner's device. Docker support is optional. Do not run containers or make Docker a prerequisite for local progress. Use synthetic data; do not describe this as ready for real healthcare use.

## Read in this order

1. [Phase status and evidence](PHASE_STATUS.md) — what is implemented, what has been verified, and the next work.
2. [Current architecture and code map](CURRENT_ARCHITECTURE.md) — active entry points, identity, access policy, data flow, and limitations.
3. [Development and verification runbook](DEVELOPMENT_RUNBOOK.md) — native setup, test isolation, CI, and working-tree precautions.
4. [Resume project roadmap](RESUME_PROJECT_ROADMAP.md) — the full ordered plan and learning goals; treat its phase descriptions as targets rather than proof of completion.
5. [Phase 2 authentication details](PHASE2_AUTH_WORK.md) — session lifecycle, permission matrix, setup, and prior test evidence.

The root [README](../readme.md) is the local setup entry point. [Phase 1 notes](PHASE1_SETUP.md) and [MySQL test setup](LOCAL_MYSQL_AUTH_TESTS.md) add detail. When documents disagree, use current code/configuration and new test results; record the discrepancy.

## Historical documents: read with caution

[PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md), [ARCHITECTURE.md](ARCHITECTURE.md), [API_REFERENCE.md](API_REFERENCE.md), [DATABASE_DESIGN.md](DATABASE_DESIGN.md), [SECURITY_AND_TESTING.md](SECURITY_AND_TESTING.md), and [INTERVIEW_PREPARATION.md](INTERVIEW_PREPARATION.md) are older snapshots in the working tree. Some describe plaintext login, JWT/local-storage identity, or `permitAll` as active. Those claims conflict with the Phase 2 implementation; verify every detail against source. They are retained for historical context, not an authoritative API specification. [LEGACY_README.md](LEGACY_README.md), [IMPLEMENTATION_GUIDE.md](IMPLEMENTATION_GUIDE.md), [PAYMENT_SOLID_TESTS.md](PAYMENT_SOLID_TESTS.md), and older frontend docs may also be stale.

## Operating rules for subsequent sessions

- First inspect the repository state, current user request, and files being changed. Existing modifications are intentional session work unless proven otherwise; never reset or overwrite them blindly.
- No protected credentials belong in documents, commands shown to the user, logs, commits, or chat. Use ignored local configuration files and environment variables. Previously exposed GitHub and PayPal credentials were reported for rotation; their actual revocation was **not verified**. Do not repeat or inspect their values.
- Keep test and development databases separate. MySQL integration tests can delete fixture rows and recreate tables. Verify the schema, host, guard, and account permissions before running them; the user's consent to discard old synthetic data is not permission to delete arbitrary databases.
- Never activate `legacy-controller-tests` in the running application. Legacy classes remain for standalone tests and contain insecure behavior.
- Prefer narrow, meaningful changes and integration tests for authorization, database invariants, and external effects. Passing mock-heavy tests alone is not proof of security or concurrency.
- Avoid asserting compliance, production readiness, measured performance, or future phases without evidence. Keep the owner informed of what was actually tested and what remains unverified.
- After meaningful work, update [PHASE_STATUS.md](PHASE_STATUS.md) with date, scope, evidence, limitations, and next action. Keep the roadmap's planned phases intact. Do not label a phase complete solely because its tests compile.

## Immediate next step

Phase 5: complete clinical workflow & audit/correction history plus server-priced billing/reconciliation hardening. Phase 4 (doctor availability, discrete clinic-timezone slots, atomic slot reservation in MySQL, safe cancellation slot release, atomic rescheduling, scoped idempotency, `409 Conflict` handling, UI slot selection/rescheduling, and real MySQL concurrency tests) and Phase 3 (modular packages, `/api/v1`, OpenAPI, Flyway `V1`–`V3`) are implemented and locally verified. See [PHASE_STATUS.md](PHASE_STATUS.md).

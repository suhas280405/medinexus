> Historical Phase 1 notes. Current authentication and local database setup are documented in [Phase 2](PHASE2_AUTH_WORK.md).

# Phase 1: native development and verification

## Why Docker is optional

Java, Node, and MySQL can run directly on Windows. This avoids running the Docker engine and a Linux VM during everyday development. No Docker installation or service was started by this change. CI uses disposable services on GitHub infrastructure.

## Changes and lessons

- **Portable startup:** `start-backend.bat` resolves the repository location using `%~dp0`. Moving or cloning the project no longer breaks a hardcoded drive path.
- **Configuration:** tracked files contain environment placeholders, not provider credentials. Copy the local settings example to supply your own database password. Environment variables override local-file values.
- **Lower idle database cost:** Hikari's development pool uses one idle connection, up to five total. This is a development default, not a throughput claim.
- **Predictable data:** automatic SQL seeding is disabled. A normal boot should not repeatedly insert sample appointments. Tables are still updated automatically for development; versioned migrations belong to Phase 3.
- **Tests without a database:** the context startup test is tagged `mysql` and excluded by default. All other existing tests still run. The opt-in `mysql-test` Maven profile includes the startup test and requires separate `TEST_DB_*` variables.
- **Mockito instrumentation:** Surefire loads Mockito as a startup agent while preserving JaCoCo's agent arguments. This avoids the failing runtime attachment mechanism seen on the local JDK 21.
- **Frontend checks:** unused bindings and an invalid ESLint directive were removed; hook dependencies were corrected. ESLint rules remain enabled. Reports/admin requests now use the configured API origin instead of a hardcoded server address.
- **Payment callback URL and CORS:** both use `FRONTEND_URL`, defaulting to local Vite. Changing deployment addresses no longer requires editing an ngrok hostname.
- **CI:** frontend dependency installation, lint, and build now run separately. Backend CI performs one Maven verify with disposable MySQL, retaining test/coverage evidence even on failure. These jobs check builds; they do not deploy.
- **Optional containers:** Node 22 replaces incompatible Node 18; build dependencies are available when compiling Vite; the frontend API origin is a build argument; health paths match Actuator; the missing initialization mount is removed; ports bind to localhost. Native MySQL and container MySQL use different host ports.

## Feature inventory

| Area | Present in code | Remaining limitation |
| --- | --- | --- |
| Patient/doctor/admin screens | Yes | Prototype access controls; Phase 2 |
| Appointment CRUD | Yes | No proven atomic slot reservation; Phase 4 |
| Medical records and text prescriptions | Yes | Access policy/correction history unfinished |
| Patient QR generation | Yes | Not prescription OCR |
| PayPal and local simulated checkout | Yes | Explicit server-side verification/reconciliation hardening remains |
| PDF/CSV reports and receipts | Yes | Some parallel implementations and historical TODOs remain |
| Tests and coverage generation | Yes | Many tests are mock-heavy; passing is not proof of concurrency/security |
| Python OCR / Go notifications | No | OCR parked; Go planned in Zone B |

## Verification boundaries

The database-free suite, frontend lint, and production build are checked locally. Docker was not executed and GitHub workflows cannot be declared green until pushed and run. Native MySQL context startup requires a deliberately provisioned disposable test database; no existing application database was modified to test setup.

## Credentials requiring owner action

Tracked PayPal credentials were replaced with placeholders. Revoke/rotate the previously exposed provider credentials. The credential was also removed from the local personal Git remote URL. Revoke the previously exposed token in GitHub; editing the remote does not revoke it. Removing a value from current files does not erase Git history. Do not paste old credentials into issues or documentation.

## Next phase

Implement authentication and authorization before exposing the app publicly. Current tests and native setup make that work easier to verify, but do not fix the underlying prototype security model.

## Local verification results

- JDK 21.0.11, compiling for Java 17: `mvnw.cmd verify` passed, including executable JAR packaging.
- 483 database-free tests passed, zero failures/errors. The MySQL-tagged startup test was intentionally excluded.
- Frontend `npm run lint`: passed with zero warnings/errors.
- Frontend `npm run build`: passed. Vite still reports a large main bundle; route splitting remains Phase 6 work.
- Compose and workflow YAML parsed; Maven XML/package JSON parsed; `git diff --check` passed.
- MySQL startup, live browser workflows, Docker builds, and hosted CI execution remain unverified locally. No Docker engine was used.

# MediNexus

Healthcare management learning project using Java 17+, Spring Boot, React 19, Vite, and MySQL 8.

For a new developer or agent, start with the [project handoff](docs/AGENT_HANDOFF.md) and [phase status](docs/PHASE_STATUS.md).

**Status: development project.** Phase 2 now uses server sessions, BCrypt credentials, role restrictions, and record ownership checks. Use synthetic data; this is not a production healthcare deployment.

Docker is optional. The recommended setup for this project is native Java + Node + MySQL.

## Local setup (Windows PowerShell)

1. Install a JDK (17 or 21), Node 22.12+ (22 LTS), and MySQL 8. Set `JAVA_HOME` to the JDK directory if the system Java launcher hangs.
2. Install frontend dependencies with `cd frontend` then `npm ci`.
3. In MySQL, create a dedicated local database/user:

```sql
CREATE DATABASE mediway_dev2;
CREATE USER 'mediway_dev2'@'localhost' IDENTIFIED BY 'choose-a-local-password';
GRANT ALL PRIVILEGES ON mediway_dev2.* TO 'mediway_dev2'@'localhost';
```

4. Copy `backend/application-local.properties.example` to `backend/application-local.properties` and set the chosen password. This file is ignored by Git. Start from the backend directory so Spring can find it.
5. Copy `frontend/.env.example` to `frontend/.env.local`.
6. From the repository root run `.\start-backend.bat`. In another terminal run `cd frontend` then `npm run dev`.

Frontend: http://localhost:5173. Backend: http://localhost:8080. Health: http://localhost:8080/actuator/health.

The application creates/updates development tables but does not automatically seed accounts. Follow the [initial administrator setup](docs/PHASE2_AUTH_WORK.md) to provision an admin, then create doctors through the admin dashboard and register patients through the UI. Old credentials are retired. Historical SQL repair scripts are not part of setup.

Local payment checkout is simulated by default; no PayPal account or ngrok is required. Sandbox provider testing is optional. Configure sandbox credentials outside Git and `PAYPAL_SIMULATED=false` when deliberately testing it. Existing fallback payment behavior still needs hardening in Phase 5.

## Testing without Docker or MySQL

```powershell
cd backend
.\mvnw.cmd verify
```

This runs the existing unit/controller tests and produces JaCoCo coverage at `target/site/jacoco/index.html`. Mockito loads as a JVM startup agent, avoiding dynamic self-attachment on newer JDKs. The database startup smoke test is tagged `mysql` and excluded by default. Existing mock-heavy tests do not prove booking concurrency or access control.

```powershell
cd frontend
npm run lint
npm run build
```

## Optional native MySQL startup check

Create a SEPARATE disposable `mediway_test` schema and a user granted access only to that schema. This test uses create/drop schema behavior. Never supply your development database URL.

```powershell
cd backend
$env:TEST_DB_URL = 'jdbc:mysql://127.0.0.1:3306/mediway_test'
$env:TEST_DB_USERNAME = 'mediway_test'
$env:TEST_DB_PASSWORD = 'your-test-only-password'
.\mvnw.cmd -Pmysql-test verify
```

Test credentials have no fallback to the application database. CI provides a disposable MySQL service and runs this profile alongside all unit tests. Containers run on GitHub's runner; Docker is not required on your laptop.

## Optional Docker setup

Run `docker compose up --build` only on a machine with Docker available. The frontend image uses Node 22 and installs build dependencies. MySQL is exposed on localhost port 3307 to avoid colliding with native MySQL. The app remains local-only and uses development credentials defined in Compose.

Vite embeds frontend variables at build time: changing a container's runtime environment does not update the compiled JavaScript. Rebuild the image when changing its API origin.

## Scope and next steps

Implemented code includes appointments, text medical records, patient QR codes, sandbox/simulated payments, receipts, and reports. Prescription OCR is not implemented and is on hold. Go notifications are planned.

See [phase roadmap](docs/RESUME_PROJECT_ROADMAP.md), [Phase 1 notes](docs/PHASE1_SETUP.md), and [historical README](docs/LEGACY_README.md). See [Phase 2 authentication and permissions](docs/PHASE2_AUTH_WORK.md). No coverage percentage or production-readiness claim is made without a fresh report.

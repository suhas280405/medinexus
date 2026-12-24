# Development and verification runbook

Snapshot: 2026-12-24. Follow [the current README](../readme.md) and [Phase 2 setup](PHASE2_AUTH_WORK.md) for exact steps. Native Windows PowerShell, Java 17/21, Node 22, and local MySQL 8 are the intended development path. Docker is optional and was not exercised in the last verification.

## Before editing

1. Run `git status --short`; read relevant source, tests, and handoff files. Preserve uncommitted/untracked work.
2. Avoid printing ignored config, connection strings containing passwords, remote URLs containing tokens, or environment variables. Never put real credentials into checked-in examples.
3. Use synthetic data. Do not start a test context configured with `create-drop` against a development or real-data schema.
4. Work from `D:\mediway` on the current machine; paths may differ in a future clone. Maven wrapper commands below are Windows; use `./mvnw` on Unix.

## Local development

- Backend runs from `backend` with `./mvnw.cmd spring-boot:run`, or via root `start-backend.bat`; frontend runs from `frontend` with `npm ci` then `npm run dev`.
- Copy `backend/application-local.properties.example` to the ignored `backend/application-local.properties`. A fresh `mediway_dev2` schema and dedicated user are documented in [Phase 2](PHASE2_AUTH_WORK.md). Development config is imported relative to the backend working directory.
- Bootstrap an administrator **only for an empty accounts table** using the opt-in local settings in the Phase 2 guide. Remove bootstrap settings after first start. Create doctor profiles through an authenticated admin; patients self-register. Do not assume old plaintext users are migrated.
- Copy `frontend/.env.example` to `frontend/.env.local`. Frontend origin and backend `FRONTEND_URL` must match for credentialed CORS. Default browser addresses are `http://localhost:5173` and backend `http://localhost:8080`. For deployment, HTTPS and secure cookies must be configured and verified separately.

## Tests and database isolation

From `backend`:

```powershell
.\mvnw.cmd verify
```

The default run excludes tests tagged `mysql`. It can check existing unit/controller tests without a database, but standalone tests for legacy controllers do not exercise the live filter chain.

For integration tests, set up the disposable `mediway_auth_test` schema with a restricted test-only user; see [LOCAL_MYSQL_AUTH_TESTS.md](LOCAL_MYSQL_AUTH_TESTS.md). Put values in the ignored `backend/application-test-local.properties` based on its example, or set `TEST_DB_URL`, `TEST_DB_USERNAME`, and `TEST_DB_PASSWORD` in the shell process. Avoid echoing or pasting credentials into chat.

```powershell
.\mvnw.cmd -Pmysql-test verify
```

The active `test` profile uses Hibernate `create-drop` and test fixture cleanup. [DisposableMySqlGuard.java](../backend/src/test/java/com/mediway/backend/DisposableMySqlGuard.java) currently accepts localhost `mediway_auth_test` or `mediway_test` URLs for the two MySQL test classes. The guard is a safety layer, not a substitute for restricted database permissions or checking the target. Never point tests at a non-disposable database. Running the MySQL profile includes the database-free tests and the startup/security integration tests.

From `frontend`:

```powershell
npm run lint
npm run build
```

The build had a large main-bundle warning in the last run. JDK and npm caches may require access outside a restricted workspace; if approval is rejected, report the exact blocked action rather than claiming success. JaCoCo reports can be stale when execution data from different builds is combined; use clean verification and cite an actual report before making coverage claims.

## CI and artifacts

[Backend CI](../.github/workflows/backend-ci.yml) runs MySQL on the GitHub runner and executes the `mysql-test` profile; [frontend CI](../.github/workflows/frontend-ci.yml) runs install, lint, and build. These hosted workflows do not require Docker on the owner's laptop. At the snapshot their hosted results were not observed. Local reports live in `backend/target/surefire-reports` and `backend/target/site/jacoco`; treat those as generated artifacts, not source.

## Authentication and common pitfalls

- To debug a browser session, inspect server status and response codes without exposing cookies or secrets. React uses credentials and fetches `/auth/csrf`; unsafe methods require the CSRF header. Login rotates the session ID; React refreshes the CSRF token. See [Phase 2](PHASE2_AUTH_WORK.md).
- `application-test-local.properties` is ignored and loaded by the test configuration; production JARs do not automatically bundle test resources. For a disposable browser smoke test using the packaged JAR, supply the test configuration explicitly and verify its database target before starting it.
- Do not activate the `legacy-controller-tests` profile in a server. Don't revive the prototype JWT/simple-token login or trust `X-User-Id` from clients.
- Docker Compose is optional, has not been validated in the last session, and must not be used against valuable data without checking volumes and environment.

## Handoff after changes

Report what changed, the exact checks performed and outcomes, what was not tested, and relevant limitations. Update [PHASE_STATUS.md](PHASE_STATUS.md) and the affected architecture/setup notes. Preserve the owner's priorities: Phase 3 next, Go later, Python OCR on hold.

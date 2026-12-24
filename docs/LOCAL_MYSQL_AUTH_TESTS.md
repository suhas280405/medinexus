# Local MySQL authentication test setup

Use MySQL Workbench to connect with your existing administrative account. Run the following after replacing the example password with a new local-only value. Do not send the password in chat or commit it.

```sql
CREATE DATABASE IF NOT EXISTS mediway_auth_test;
CREATE USER 'mediway_auth_test'@'localhost' IDENTIFIED BY 'REPLACE_WITH_A_NEW_LOCAL_PASSWORD';
GRANT ALL PRIVILEGES ON mediway_auth_test.* TO 'mediway_auth_test'@'localhost';
```

The grant applies only to the disposable test schema. Existing application data is not involved. Tests use create/drop table behavior, so never point them at another schema.

In a PowerShell terminal, from `backend`:

```powershell
$env:TEST_DB_URL = 'jdbc:mysql://127.0.0.1:3306/mediway_auth_test'
$env:TEST_DB_USERNAME = 'mediway_auth_test'
$env:TEST_DB_PASSWORD = 'your-new-local-password'
.\mvnw.cmd -Pmysql-test verify
```

These variables exist in that terminal process and its children. An agent running in a different process does not automatically inherit them. You can run the command yourself and share the non-secret result. A standard `.env` file is not automatically read by Spring Boot; the project currently imports an ignored `application-local.properties` for development only.

## Local ignored configuration

Instead of environment variables, copy `backend/application-test-local.properties.example` to `backend/application-test-local.properties` and set the three `TEST_DB_*` values there. This file is imported only by the test profile, ignored by Git and excluded from the Docker build context. Never use real patient data in this schema.

## Implementation and verification

The clean account model is connected to registration and session login. New secured controllers enforce roles and profile ownership, and React restores the server session rather than trusting local storage. `SecurityFlowMySqlTest` exercises the real security filter chain and MySQL repositories. See [Phase 2 details](PHASE2_AUTH_WORK.md).

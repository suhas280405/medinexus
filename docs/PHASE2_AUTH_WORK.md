# Phase 2: session authentication and record authorization

## Implemented architecture

`accounts` is the sole authentication store. Email is normalized and unique; credentials are BCrypt hashes; roles are assigned on the server. Patient and doctor profile rows have their own IDs. Each account stores its immutable profile link, and `AccountPrincipal` carries both account and profile IDs so equal numbers from different tables cannot confer access.

Public registration creates a patient account and profile in one transaction. Doctor and administrator provisioning requires an administrator. Legacy plaintext account credentials do not authenticate. Use a fresh development schema for the clean-data setup; the change does not delete or migrate the original data.

Legacy controllers remain annotated for their historical standalone tests, under the inactive `legacy-controller-tests` profile. Do not activate that profile in a running application. New secured controllers replace their HTTP mappings. Prototype `/patients/login`, `/doctors/login`, `/admin/login`, and registration aliases are denied. JWT/local-storage identity is no longer used by the live flow.

## How Spring Security works here

1. React obtains a session-bound CSRF token from `GET /auth/csrf`.
2. `POST /auth/register` validates input and creates only a patient account, regardless of extra client role fields.
3. `POST /auth/login` uses `AuthenticationManager` and `DaoAuthenticationProvider` with the clean account service and BCrypt encoder.
4. Successful authentication changes the session ID to prevent session fixation and explicitly saves the authenticated `SecurityContext` in `HttpSessionSecurityContextRepository`.
5. The browser receives an HttpOnly session cookie. React fetches `/auth/me` to restore identity after page reload; account/role values in local storage are discarded.
6. The filter chain denies access by default, allows only listed public routes, and restricts role-specific routes. Method checks add another boundary on provisioning and clinical writes.
7. `AccessPolicy` checks each appointment/record/patient against the verified principal. Retained billing controllers receive a compatibility header generated exclusively from the authenticated principal; client `X-User-Id` values are discarded.
8. Account existence, enabled status, role, and credential hash are rechecked on each authenticated request. Disabling an account or changing its password invalidates existing sessions on their next request.
9. Mutations, including login and logout, require CSRF tokens. React refreshes its token lifecycle after login/logout. Password changes end the current session and revoke other sessions through credential revalidation.

Session timeout is 30 minutes. Local cookies use SameSite=Lax and HttpOnly. Set `SESSION_COOKIE_SECURE=true` with HTTPS when deployed. The configured `FRONTEND_URL` must match the actual frontend origin, including port; development defaults to `http://localhost:5173`.

## Permission matrix

| Operation | Patient | Doctor | Admin |
| --- | --- | --- | --- |
| Register publicly | Patient role only | No | No |
| Read directory of enabled clean doctor accounts | Yes | Yes | Yes |
| Provision accounts / disable other accounts | No | No | Yes |
| List appointments | Own | Assigned | All |
| Read/cancel appointment | Own | Assigned | All |
| Book appointment | Self only | No | No |
| Update appointment status | Cancel own only | Assigned | All |
| Read patient/profile records | Self | Linked patient | Administrative access |
| Create clinical record | No | Linked patient; author derived from principal | No |
| Edit/delete clinical record | No | Author only, while relationship remains valid | No |
| Payments and receipts | Self only | No | Operational reports only |
| Hospital reports and exports | No | No | Yes |

A doctor-patient relationship means at least one non-cancelled appointment for that doctor and patient. Cancelling the last such appointment removes that relationship. Both `/medical-records` and `/api/medical-records` enforce the same policy. Submitted doctor IDs, patient IDs, or record dates cannot override the verified author or the booking patient. Clinical edits do not accept ownership-field changes.

## Initial administrator and fresh development data

Create a separate development schema/user in MySQL Workbench. This preserves your old test data:

```sql
CREATE DATABASE mediway_dev2;
CREATE USER 'mediway_dev2'@'localhost' IDENTIFIED BY 'CHOOSE_A_LOCAL_PASSWORD';
GRANT ALL PRIVILEGES ON mediway_dev2.* TO 'mediway_dev2'@'localhost';
```

Copy `backend/application-local.properties.example` to `backend/application-local.properties` and configure:

```properties
DB_URL=jdbc:mysql://127.0.0.1:3306/mediway_dev2
DB_USERNAME=mediway_dev2
DB_PASSWORD=your-local-password
app.bootstrap-admin.enabled=true
BOOTSTRAP_ADMIN_EMAIL=your-local-admin@example.org
BOOTSTRAP_ADMIN_PASSWORD=choose-a-new-password-at-least-eight-characters
```

Start from the backend directory, or use the root `start-backend.bat`. The opt-in bootstrap provisions an administrator only when the clean accounts table is empty. After the first successful start, remove the three bootstrap settings before restarting. Bootstrapping refuses a nonempty account table instead of silently changing existing credentials. No default administrator password is provided.

Log in with the provisioned admin, create doctors in Manage Doctors, and register patients normally. Account disabling preserves medical/appointment history and ends access; the admin cannot disable their own account through the management endpoint. Password recovery email delivery is outside this change; old prototype accounts should be recreated in the fresh schema.

## Verification

Default: `cd backend` then `mvnw.cmd verify` runs the database-free tests. `mvnw.cmd -Pmysql-test verify` also runs MySQL startup and complete MockMvc authentication/access flows through the actual filter chain with real repositories and BCrypt.

The flow tests cover patient registration despite a requested ADMIN role, good/bad credentials, CSRF enforcement, session ID rotation, account creation by admins, scoped appointment lists, forged identity headers, doctor relationships, both record aliases, clinical write denial, payment ownership on create/execute/token/cancel, server-side pricing, receipt isolation, old-login denial, logout, password-session revocation, and disabled-account login rejection.

The MySQL flow test has a startup guard accepting only localhost schemas named `mediway_auth_test` or `mediway_test`, before destructive fixture cleanup. It never falls back to the development database. Credentials belong in the ignored `backend/application-test-local.properties` or `TEST_DB_*` environment variables. See [MySQL setup](LOCAL_MYSQL_AUTH_TESTS.md).

Frontend checks: `npm run lint` and `npm run build` from `frontend`. Browser smoke-test results are recorded after verification; build success alone does not establish browser behavior.

## Remaining later-phase work

Versioned schema migrations and stronger database relationships remain Phase 3. Atomic slot reservation and scheduling invariants remain Phase 4. Clinical edit history and payment reconciliation remain Phase 5. The local payment provider is simulated; this phase secures its access boundaries but does not claim a production billing integration or healthcare compliance. Existing landing-page marketing content and large bundle size remain frontend work.

References: [Spring Security session persistence](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html), [CSRF for SPAs](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).

## Observed browser verification

A temporary packaged backend on port 8081 and Vite on port 5174 used the dedicated local MySQL test schema. Browser checks exercised:

- Initial-admin login, authenticated dashboard requests, session restoration after reload, and logout.
- Doctor provisioning through the actual admin screen.
- Patient registration and login through the actual forms, followed by booking a doctor appointment.
- Doctor login, scoped patient/appointment display, and creation of a clinical record through the form.
- Patient login and visibility of their own newly created clinical record on Profile.
- Denial of the admin page after inserting a forged ADMIN identity into local storage.
- HttpOnly, SameSite=Lax session cookie flags; no auth token or identity persisted in local storage.
- Password change through Profile, sign-out, rejection of the old password, and successful login with the replacement.

The browser used synthetic accounts and records only. Expected 401 responses occurred for anonymous session restoration and deliberately incorrect credentials. Local payment execution was tested with the simulated provider in the MySQL filter-chain suite, not against a live payment provider.

## Final local check results

`mvnw.cmd -Pmysql-test verify`: 495 tests, zero failures/errors/skips, executable JAR packaged successfully. The run used local MySQL 8.0.40 and JDK 21 compiling for Java 17. `npm run lint`: no errors or warnings. `npm run build`: passed, with the existing large-bundle warning. `git diff --check`: passed. Temporary browser servers were stopped after verification. Hosted GitHub CI has not been executed from this local session.

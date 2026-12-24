# Current architecture and code map

Snapshot: 2026-12-24. This describes the local Phase 2 working tree; check code and active profiles before changing it.

```text
React / Vite  -- session cookie + CSRF -->  Spring Boot (one deployable application)
                                              |-- account + security filters
                                              |-- secure appointment/people/record/profile controllers
                                              |-- retained PayPal, receipt and reporting controllers
                                              +--> Spring Data JPA --> MySQL
```

This is a single Spring Boot backend, not a microservice deployment. `backend/src/main/java/com/mediway/backend` and `mediway` names are historical; the repository/product is MediNexus. The frontend is under `frontend/src`. Java target 17, Spring Boot 3.4.10, React 19, Vite 7, and MySQL 8 are specified in the checked-in build/configuration; confirm current dependencies before relying on exact versions.

## Active code paths

| Area | Start reading | Responsibility / caution |
| --- | --- | --- |
| Authentication | [SessionAuthController](../backend/src/main/java/com/mediway/backend/account/SessionAuthController.java), [AccountService](../backend/src/main/java/com/mediway/backend/account/AccountService.java), [Account](../backend/src/main/java/com/mediway/backend/account/Account.java) | Patient registration, login/me/logout/password change, BCrypt, role and profile link |
| Security | [SimpleSecurityConfig](../backend/src/main/java/com/mediway/backend/config/SimpleSecurityConfig.java), [VerifiedIdentityFilter](../backend/src/main/java/com/mediway/backend/config/VerifiedIdentityFilter.java), [AccessPolicy](../backend/src/main/java/com/mediway/backend/secure/AccessPolicy.java) | Allowlist/default deny, CSRF, sessions, role and object access, billing identity adapter |
| Appointments | [SecureAppointmentsController](../backend/src/main/java/com/mediway/backend/secure/SecureAppointmentsController.java), [AppointmentRepository](../backend/src/main/java/com/mediway/backend/repository/AppointmentRepository.java) | Role-scoped access and booking; no atomic slot reservation yet |
| Clinical records | [SecureRecordsController](../backend/src/main/java/com/mediway/backend/secure/SecureRecordsController.java) | Both medical-record URL prefixes; author and patient checks |
| Profiles and users | [SecurePeopleController](../backend/src/main/java/com/mediway/backend/secure/SecurePeopleController.java), [SecureProfileController](../backend/src/main/java/com/mediway/backend/secure/SecureProfileController.java), [AdminBootstrap](../backend/src/main/java/com/mediway/backend/account/AdminBootstrap.java) | Doctor directory, role provisioning/disable, patient profile, opt-in first admin |
| Billing | [BillingOwnership](../backend/src/main/java/com/mediway/backend/secure/BillingOwnership.java), [SimplePayPalController](../backend/src/main/java/com/mediway/backend/controller/SimplePayPalController.java), [ReceiptController](../backend/src/main/java/com/mediway/backend/controller/ReceiptController.java) | Ownership adapter around retained code; simulated checkout and receipt logic need Phase 5 hardening |
| Reporting | [SimpleReportsController](../backend/src/main/java/com/mediway/backend/controller/SimpleReportsController.java), [ReportController](../backend/src/main/java/com/mediway/backend/controller/ReportController.java) | Admin reporting/export; inspect actual mapped URLs and security matchers |
| Frontend session | [api.js](../frontend/src/api/api.js), [AuthContext.jsx](../frontend/src/context/AuthContext.jsx), [ProtectedRoute.jsx](../frontend/src/components/ProtectedRoute.jsx), [App.jsx](../frontend/src/App.jsx) | Session restore, CSRF, Axios/fetch adapters, route UX; backend is authority |
| UI workflows | [Login.jsx](../frontend/src/pages/Login.jsx), [Register.jsx](../frontend/src/pages/Register.jsx), [BookAppointment.jsx](../frontend/src/pages/BookAppointment.jsx), [DoctorDashboard.jsx](../frontend/src/pages/DoctorDashboard.jsx), [AdminDashboard.jsx](../frontend/src/pages/AdminDashboard.jsx) | Understand client contracts before refactoring endpoints |

Old `SimpleAuthController`, `SimpleAppointmentController`, `SimpleMedicalRecordController`, `MedicalRecordController`, `PatientController`, `DoctorController`, `AdminController`, and `SimpleProfileController` are annotated with the inactive `legacy-controller-tests` profile. Their standalone tests do not demonstrate live HTTP security. Legacy JWT classes and old service code remain in the tree; do not assume they are the active login flow. Never enable the legacy profile on a running app.

## Identity and access invariants

- `Account` is the login identity. `AccountPrincipal.accountId()` is an account key; `profileId()` refers to the patient `User` or `Doctor` row depending on role. Their numeric values can overlap across tables and must not be interchanged.
- Registration creates only patient accounts. The first admin is provisioned explicitly into an empty account table; admins can provision doctors/admins. Existing prototype accounts are not migrated.
- Authentication persists in a server session via HttpOnly cookie. The browser obtains a CSRF token and sends it for mutations. React client role checks are for navigation; enforce permissions on the backend.
- `AccessPolicy` considers a doctor linked to a patient when a **non-cancelled** appointment exists. A patient reads their own records; linked doctors can read records, and a doctor can change records they authored while the relationship exists. Admin access is operationally broad in the current implementation. Re-evaluate policy deliberately with the user before changing semantics.
- Legacy billing controllers expect `X-User-Id`. `VerifiedIdentityFilter` overwrites that value with the authenticated profile ID; `BillingOwnership` checks request-body payment operations and sets a server-side fixed amount. When refactoring, preserve the entire chain and test all billing routes, including receipt early-return paths; do not trust a client-provided ID.
- The reports controllers and administrative routes can expose broad data and must remain admin restricted. Verify every new endpoint and alias against the default-deny filter chain.

## Data and integrity

The JPA entities include `User`, `Doctor`, `Appointment`, `MedicalRecord`, `Payment`, `Receipt`, and `Account`. Many links are scalar IDs rather than enforced relational mappings; data constraints and migrations remain Phase 3 work. The default development config uses `ddl-auto=update`, `spring.sql.init.mode=never`, and no automatic sample accounts. The test profile uses `create-drop`: use only the guarded disposable schema.

The current slot booking path checks doctor availability/future time but does not implement a database-backed atomic slot reservation. Payment paths support simulated PayPal behavior and fixed consultation fee; provider outcome/retry/reconciliation are not yet a production billing design. Reports and lists include `findAll`/in-memory filtering paths. Do not infer reliable performance, concurrent booking protection, clinical safety, or production readiness.

## Technical debt worth preserving in the handoff

- Several controllers handle business logic directly and older parallel implementations remain. Consolidate gradually with integration tests; don't turn off security to keep a screen working.
- Some APIs serialize JPA entities; credential fields are hidden but response DTOs and validation should be improved.
- Browser integration was smoke-tested, not established as a committed automated end-to-end suite. Large Vite bundle remains.
- User/password provisioning and session state are local/development-focused; production deployment, secure cookies under HTTPS, session scaling, secrets management, password recovery, and operational review require separate work.
- `docs/` contains older API/architecture snapshots; consult [AGENT_HANDOFF.md](AGENT_HANDOFF.md) for source priority.

# MediNexus Architecture & Structural Design

## 1. High-Level System Architecture

MediNexus is architected as a decoupled, multi-tiered Client-Server system following modern RESTful design principles.

```mermaid
graph TD
    subgraph Client [Frontend Layer - React 19 / Vite]
        UI[Single Page Application]
        Axios[Axios HTTP Client with Interceptor]
        State[AuthContext / LocalStorage]
        UI --> Axios
        State -.-> Axios
    end

    subgraph Network [Network & Gateways]
        CORS[CORS Filter]
        SecFilter[Spring Security FilterChain]
    end

    subgraph Backend [Backend Layer - Spring Boot 3.4.10]
        subgraph Controllers [REST API Controllers]
            AuthCtrl[SimpleAuthController]
            ApptCtrl[SimpleAppointmentController]
            DocCtrl[DoctorController]
            PayCtrl[SimplePayPalController]
            MedCtrl[SimpleMedicalRecordController]
            AdminCtrl[AdminController]
            RcptCtrl[ReceiptController]
            RepCtrl[SimpleReportsController]
        end

        subgraph Services [Service Layer / Business Logic]
            DocSvc[DoctorService]
            AdminSvc[AdminService]
            PtSvc[PatientService]
            QRSvc[QRCodeService]
        end

        subgraph Repositories [Data Access Layer - Spring Data JPA]
            UserRepo[UserRepository]
            DocRepo[DoctorRepository]
            ApptRepo[AppointmentRepository]
            PayRepo[PaymentRepository]
            RcptRepo[ReceiptRepository]
            MedRepo[MedicalRecordRepository]
            AdminRepo[AdminRepository]
        end

        subgraph Entities [Domain Entity Layer]
            UserE[User]
            DocE[Doctor]
            ApptE[Appointment]
            PayE[Payment]
            RcptE[Receipt]
            MedE[MedicalRecord]
            AdminE[Admin]
        end
    end

    subgraph External [External Integrations]
        PayPalAPI[PayPal REST API Sandbox]
        MySQL[(MySQL 8 Database: mediwaydb)]
    end

    Axios -->|JSON over HTTP :8080| CORS
    CORS --> SecFilter
    SecFilter --> Controllers
    Controllers --> Services
    Controllers --> Repositories
    Services --> Repositories
    Repositories --> Entities
    Entities -->|JDBC / Hibernate| MySQL
    PayCtrl -->|PayPal REST SDK| PayPalAPI
```

---

## 2. Directory Structure & Key Components

### Backend Directory Layout (`backend/src/main/java/com/mediway/backend`)

```text
com.mediway.backend/
├── MediWayBackendApplication.java       # Spring Boot main bootstrap class (@SpringBootApplication)
├── config/
│   ├── SimpleSecurityConfig.java         # SecurityFilterChain, password encoder, CORS config
│   ├── JwtAuthenticationFilter.java      # OncePerRequestFilter for Bearer token validation
│   ├── PayPalConfig.java                 # APIContext bean configuration for PayPal credentials
│   └── CorsConfig.java                   # Additional WebMvcConfigurer CORS configuration
├── controller/
│   ├── SimpleAuthController.java         # /auth endpoints (register, login, doctor-login, admin-login)
│   ├── SimpleAppointmentController.java  # /appointments endpoints (CRUD, /my, /status)
│   ├── DoctorController.java             # /doctors & /api/doctors endpoints (listing, specialization filters)
│   ├── SimplePayPalController.java       # /paypal endpoints (create, execute, status, simulated)
│   ├── SimpleMedicalRecordController.java# /medical-records endpoints (records by patient/doctor)
│   ├── MedicalRecordController.java      # /api/medical-records (alternative role-checking controller)
│   ├── ReceiptController.java            # /payments endpoints (generate-receipt, PDF download, QR view)
│   ├── AdminController.java              # /api/admin endpoints (dashboard stats, doctor management)
│   ├── PatientController.java            # /api/patients endpoints (patient management)
│   ├── SimpleProfileController.java      # /profile endpoints (user profile and password update)
│   ├── SimpleReportsController.java      # /reports endpoints (admin analytics, CSV/PDF export)
│   └── ReportController.java             # /api/reports endpoint
├── entity/
│   ├── User.java                         # Patient/general user account entity
│   ├── Doctor.java                       # Medical practitioner profile entity
│   ├── Appointment.java                  # Appointment booking schedule entity
│   ├── Payment.java                      # Financial transaction entity
│   ├── Receipt.java                      # Payment invoice and PDF metadata entity
│   ├── MedicalRecord.java                # Clinical records, diagnoses, and prescriptions
│   └── Admin.java                        # System administrator credentials entity
├── repository/
│   ├── UserRepository.java               # JpaRepository<User, Long>
│   ├── DoctorRepository.java             # JpaRepository<Doctor, Long>
│   ├── AppointmentRepository.java        # JpaRepository<Appointment, Long>
│   ├── PaymentRepository.java            # JpaRepository<Payment, Long>
│   ├── ReceiptRepository.java            # JpaRepository<Receipt, Long>
│   ├── MedicalRecordRepository.java      # JpaRepository<MedicalRecord, Long>
│   └── AdminRepository.java              # JpaRepository<Admin, Long>
├── security/
│   ├── JwtUtil.java                      # JWT parsing, signing, validation, claims extraction
│   └── CustomUserDetailsService.java     # UserDetailsService implementation for Spring Security
├── service/
│   ├── DoctorService.java                # Doctor search, validation, and profile business logic
│   ├── AdminService.java                 # Admin dashboard aggregations and doctor CRUD
│   ├── PatientService.java               # Patient listing and detail lookup
│   └── QRCodeService.java                # ZXing byte generation service for QR codes
└── exception/
    ├── ResourceNotFoundException.java    # Custom 404 runtime exception
    ├── GlobalExceptionHandler.java       # @ControllerAdvice for centralized error handling
    └── DuplicateResourceException.java   # Duplicate entity exception
```

---

## 3. Layer Responsibilities & Design Patterns

1. **Controllers (`@RestController`)**:
   - Act as HTTP endpoints mapping incoming requests (`@GetMapping`, `@PostMapping`, etc.) to Java handler methods.
   - Deserialize JSON payloads to POJOs or generic maps via `@RequestBody`.
   - Inspect headers (`@RequestHeader("X-User-Id")`) and path variables (`@PathVariable`).
   - Return HTTP status codes (`200 OK`, `400 Bad Request`, `401 Unauthorized`, `404 Not Found`, `500 Internal Server Error`) wrapped in `ResponseEntity<T>`.

2. **Services (`@Service`)**:
   - Encapsulate reusable domain business logic, computations, validations, and external library orchestrations (such as ZXing in `QRCodeService.java`).
   - *Architectural Observation:* While `DoctorService` and `AdminService` implement classic service layer abstraction, several controllers (`SimpleAppointmentController`, `SimplePayPalController`, `SimpleAuthController`) communicate directly with repositories for rapid execution.

3. **Repositories (`@Repository`)**:
   - Extend `JpaRepository<T, ID>`, which provides standard CRUD methods (`save`, `findById`, `findAll`, `deleteById`) without writing SQL.
   - Declare Spring Data query methods (e.g., `findByEmail(String email)`, `findByPatientIdOrderByRecordDateDesc(Long patientId)`).

4. **Entities (`@Entity`, `@Table`)**:
   - POJOs mapped to relational tables using JPA annotations (`@Id`, `@GeneratedValue`, `@Column`, `@Enumerated`).
   - Use lifecycle hooks like `@PrePersist` to initialize timestamps and default statuses.

5. **Security Configuration (`SimpleSecurityConfig`)**:
   - Defines the `SecurityFilterChain` bean.
   - In the active configuration, CSRF is disabled for REST clients, and `authorizeHttpRequests(authz -> authz.anyRequest().permitAll())` allows seamless interaction across the frontend prototype, with fine-grained checks handled within controllers or through header interceptors.

---

## 4. Interaction Flow Between Frontend & Backend

1. **Authentication Flow**:
   - The user inputs credentials into `frontend/src/pages/Login.jsx`.
   - Axios posts to `http://localhost:8080/auth/login`.
   - `SimpleAuthController.java` verifies user credentials against `UserRepository`.
   - On success, it returns a token string (`simple-token-<userId>`) and user metadata.
   - The frontend saves `mediway_token` and `mediway_user` into browser `localStorage`.

2. **Authenticated Request Flow**:
   - Every subsequent Axios request passes through `frontend/src/api/api.js`.
   - The interceptor attaches:
     - `Authorization: Bearer <token>`
     - `X-User-Id: <user.id>`
   - Controllers in the backend read `X-User-Id` using `@RequestHeader(value = "X-User-Id", required = false)` to identify the acting user and scope the data (such as in `/appointments/my` or `/paypal/create`).

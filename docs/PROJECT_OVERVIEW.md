# MediNexus Project Overview & Technology Stack

## 1. Project Purpose & Executive Summary

**MediNexus** (originally MediWay) is a full-stack, distributed healthcare workflow platform designed to streamline operations across patients, medical practitioners (doctors), and hospital administrators. It bridges scheduling, teleconsultations, electronic health record (EHR) management, digital invoicing with PayPal, and analytics into a single responsive web portal.

### Target Personas:
1. **Patients**:
   - Register and authenticate accounts.
   - Browse doctors filtered by medical specialty, availability, and consultation rates.
   - Book and cancel appointments.
   - Pay consultation fees through PayPal Sandbox.
   - Access digital invoices and receipts with embedded verification QR codes.
   - View their own medical notes, prescription regimens, and diagnostic histories.
2. **Doctors**:
   - View daily, weekly, and total scheduled appointments.
   - Update appointment status (`SCHEDULED` -> `COMPLETED` / `CANCELLED`).
   - Create, edit, and maintain clinical medical records (Diagnoses, Treatment Plans, Rx Prescriptions, Clinical Notes).
   - View patient medical history timelines and profile metrics.
3. **Administrators**:
   - Hospital-wide dashboard tracking patient registrations, active doctors, appointment throughput, and total financial revenue.
   - Manage doctor rosters (Add/Delete/Update doctors).
   - Generate exportable CSV and PDF reporting summaries.

---

## 2. Technology Stack & Role Analysis

| Layer | Technology | Version | Purpose in Codebase | Technical Rationale |
|---|---|---|---|---|
| **Backend Framework** | Spring Boot | `3.4.10` | Core application framework | Provides dependency injection, auto-configuration, embedded Tomcat HTTP server, and rapid API building. |
| **Java Platform** | OpenJDK / Java | `17` (Runs on 21) | Runtime environment | Long-Term Support (LTS) version providing records, pattern matching, sealed classes, and modern GC performance. |
| **Build & Dependency Management** | Apache Maven | `3.9.11` | Dependency resolution & lifecycle | Manages transitive dependencies, runs JaCoCo coverage, packaging into runnable jar via `./mvnw.cmd`. |
| **ORM / Data Access** | Spring Data JPA / Hibernate | 3.4.10 starter | Database abstraction & CRUD | Maps Java entity classes to MySQL tables, generates automatic dynamic repository queries (`findByEmail`, etc.). |
| **Relational Database** | MySQL | `8.0+` | Persistent primary store | ACID-compliant relational data store with foreign key integrity and transactional isolation. |
| **Security Layer** | Spring Security | 6.x (via Boot 3.4) | Authentication & CORS | Configures HTTP security filter chain, password encoders, and CORS configuration. |
| **JWT Library** | JJWT (`jjwt-api`, `jjwt-impl`, `jjwt-jackson`) | `0.11.5` | Stateless token handling | Generates, parses, and signs JSON Web Tokens for API requests. |
| **Payment Gateway** | PayPal REST SDK (`rest-api-sdk`) | `1.14.0` | Digital checkout & webhook | Communicates with PayPal REST API v1/v2 to create payments, execute approvals, and handle returns. |
| **Document Generation** | iText 7 (`kernel`, `layout`, `io`) | `7.2.5` | Dynamic PDF creation | Generates hospital receipts and bills as downloadable PDF files directly in byte arrays. |
| **2D Barcode Engine** | ZXing Core & JavaSE | `3.5.2` | QR code generation | Encodes patient and receipt verification payloads into PNG byte streams embedded into PDFs and frontend views. |
| **Frontend Framework** | React | `19.1.1` | Single-page application UI | Declarative, component-based view layer utilizing hooks (`useState`, `useEffect`, `useContext`). |
| **Frontend Build Tool** | Vite | `7.1.7` | Dev server & production bundler | Lightning-fast Hot Module Replacement (HMR) and optimized Rollup-based production builds. |
| **CSS & Design Engine** | TailwindCSS | `4.1.14` | Utility-first CSS styling | Modern utility-first styling with `@tailwindcss/vite` plugin. |
| **Motion & Animation** | Framer Motion & GSAP | `12.23.24` / `3.13.0` | UI animations | Hardware-accelerated UI transitions, modal animations, and interactive hero section graphics. |
| **3D Rendering** | Three.js / React Three Fiber | `0.180.0` / `9.4.0` | 3D graphics | Renders interactive 3D elements in landing/hero sections. |
| **HTTP Client** | Axios | `1.12.2` | Frontend API client | Handles REST calls with global interceptors for Bearer tokens and `X-User-Id` headers. |
| **Charts & Metrics** | Recharts | `3.2.1` | Data visualization | Renders revenue trends, appointment statuses, and patient demographics in admin dashboards. |
| **Unit & Integration Testing** | JUnit 5 + Mockito + MockMvc + JaCoCo | Boot 3.4 Starter | Test automation | Provides unit testing with mocked repositories, controller MockMvc testing, and JaCoCo coverage reports. |

---

## 3. Dependency Inventory & Key Configuration

### Backend Dependencies (`backend/pom.xml`)
- `spring-boot-starter-web`: Embedded Tomcat container, Spring MVC REST engine, Jackson JSON parsing.
- `spring-boot-starter-data-jpa`: Hibernate 6 ORM, HikariCP connection pooling, Spring Data Repository proxies.
- `spring-boot-starter-security`: Spring Security core filter chain.
- `spring-boot-starter-validation`: Jakarta Bean Validation API and Hibernate Validator (`@NotNull`, `@Size`).
- `spring-boot-starter-actuator`: Health check and metrics endpoints (`/actuator/health`).
- `mysql-connector-j`: Official JDBC driver for MySQL 8 connectivity.
- `lombok`: Compile-time annotation processor for getters, setters, and constructors.
- `jjwt-api`, `jjwt-impl`, `jjwt-jackson`: JJWT library suite for HMAC-SHA signing and JSON parsing.
- `paypal/rest-api-sdk (1.14.0)`: Client SDK for PayPal Payments API.
- `zxing/core`, `zxing/javase (3.5.2)`: QR Code generation matrix writer.
- `itext7 (7.2.5)`: PDF document generation engine.
- `spring-boot-starter-test` & `spring-security-test`: JUnit Jupiter, AssertJ, Hamcrest, Mockito, Spring TestContext framework.

### Frontend Dependencies (`frontend/package.json`)
- `react-router-dom (7.9.4)`: Client-side routing across `/login`, `/register`, `/appointments`, `/doctor-dashboard`, `/admin-dashboard`, `/payments`.
- `@paypal/react-paypal-js (8.9.2)`: React wrapper for PayPal JS SDK.
- `lucide-react (0.545.0)` & `react-icons (5.5.0)`: Iconography.
- `qrcode.react (4.2.0)`: Client-side SVG/Canvas QR rendering for patient passes.
- `jspdf (2.5.2)` & `html2canvas (1.4.1)`: Client-side PDF fallback generator.

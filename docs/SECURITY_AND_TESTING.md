# MediNexus Security, Testing, and Deployment Audit

## 1. Security Architecture & Threat Analysis

### A. Current Security Posture
1. **Spring Security Configuration (`SimpleSecurityConfig.java`)**:
   - `authorizeHttpRequests(authz -> authz.anyRequest().permitAll())` is currently active.
   - All HTTP endpoints are reachable without a mandatory 401 challenge at the servlet filter layer.
   - CSRF protection is explicitly disabled (`csrf.disable()`), which is standard for stateless REST APIs using token headers, but requires defense against cross-site request forgery if session cookies are ever introduced.
2. **Identity Derivation & Spoofing Vulnerability**:
   - In `frontend/src/api/api.js`:
     ```javascript
     const user = JSON.parse(userStr);
     if (user && user.id) {
       config.headers['X-User-Id'] = user.id;
     }
     ```
   - In controllers (`SimpleAppointmentController`, `ReceiptController`, `SimplePayPalController`):
     ```java
     @GetMapping("/my")
     public ResponseEntity<?> getMyAppointments(@RequestHeader(value = "X-User-Id", required = false) Long userId)
     ```
   - **Critical Vulnerability / Architecture Flaw**: The backend trusts the client-supplied `X-User-Id` HTTP request header rather than extracting the authenticated principal from a cryptographically validated JWT in `SecurityContextHolder`. An attacker can manipulate this header using Postman or cURL to impersonate any patient ID and view their appointments or medical records.
3. **Password Storage**:
   - `SimpleAuthController.java` stores and compares passwords as plain strings:
     ```java
     user.setPassword(password); // In production, you should hash this!
     if (!user.getPassword().equals(password)) { ... }
     ```
   - *Remediation*: The `BCryptPasswordEncoder` bean is already declared in `SimpleSecurityConfig.java`. It must be injected into `SimpleAuthController` to encode on registration (`passwordEncoder.encode(rawPassword)`) and verify on login (`passwordEncoder.matches(rawPassword, user.getPassword())`).
4. **JWT Verification Filter (`JwtAuthenticationFilter.java`)**:
   - The filter contains logic to extract and validate claims with `JwtUtil`.
   - However, it has an explicit bypass clause:
     ```java
     if (jwt.startsWith("simple-token-")) {
         filterChain.doFilter(request, response);
         return;
     }
     ```
   - Because `SimpleAuthController` issues `simple-token-<userId>`, these mock tokens bypass cryptographic signature checks.

---

## 2. Testing Suite Verification

### A. Real-Time Verified Test Execution
We executed the Maven test suite using `./mvnw.cmd test -Dtest="SimpleAuthControllerTest,SimpleAppointmentControllerTest"`:
- **`SimpleAppointmentControllerTest`**: **19 tests run, 0 failures, 0 errors**.
- **`SimpleAuthControllerTest`**: **18 tests run, 0 failures, 0 errors**.
- **Total Verified Tests in Pass**: **37 tests passed in 28.09 seconds**.
- **JaCoCo Analysis**: Loaded `jacoco.exec` with 35 analyzed backend classes.

### B. What the Tests Actually Verify
- **Controller Unit Tests with MockMvc**:
  - Validates HTTP response codes (`status().isOk()`, `status().isUnauthorized()`).
  - Verifies JSON structure with JSONPath assertions (`jsonPath("$.success").value(true)`).
  - Mocks repository calls (`Mockito.when(userRepository.findByEmail(...)).thenReturn(...)`).
- **Absence of End-to-End Browser Tests**:
  - The frontend currently has ESLint configured (`npm run lint`), but does not have automated Cypress, Playwright, or Jest integration tests committed in the repository.

---

## 3. Deployment, Environment Configuration, & Run Guide

### A. Environment Prerequisites
- **Java**: JDK 17 or higher (Verified running smoothly on Oracle JDK 21).
- **Node.js**: v18+ (Verified v22.18.0 with npm 10.9.3).
- **MySQL**: 8.0+ running on port `3306`.

### B. Step-by-Step Local Startup

#### 1. Database Initialization
In MySQL:
```sql
CREATE DATABASE mediwaydb;
CREATE USER 'root'@'localhost' IDENTIFIED BY 'suhas'; -- or your local password
GRANT ALL PRIVILEGES ON mediwaydb.* TO 'root'@'localhost';
FLUSH PRIVILEGES;
```

#### 2. Backend Startup
From repository root:
```powershell
cd d:\mediway\backend
.\mvnw.cmd spring-boot:run
```
The API server starts on `http://localhost:8080`.

#### 3. Frontend Startup
From repository root:
```powershell
cd d:\mediway\frontend
npm install
npm run dev
```
The Vite development server starts on `http://localhost:5173`.

### C. Docker Compose Configuration (`docker-compose.yml`)
The repository includes a root `docker-compose.yml` orchestrating:
1. `mysql-db`: MySQL 8.0 image with volume mounts for persistence.
2. `backend`: Built via `backend/Dockerfile` using OpenJDK 17.
3. `frontend`: Built via `frontend/Dockerfile` using Node 18/Nginx.
To launch the entire containerized stack:
```powershell
docker-compose up --build
```

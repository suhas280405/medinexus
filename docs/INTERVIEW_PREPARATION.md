# MediNexus Interview Preparation Guide: 30+ Questions & Answers

This interview guide is categorized by core engineering pillars, offering simple explanations followed by production-grade, technically precise interview answers with follow-up questions.

---

## 1. Project Explanation & Architecture

### Q1: Can you give a 2-minute overview of MediNexus?
- **Simple Explanation**: MediNexus is a complete healthcare portal where patients can schedule appointments and pay online, doctors can manage electronic medical records, and admins can track revenue and operations.
- **Technical Answer**: MediNexus is a decoupled full-stack hospital management platform built on Spring Boot 3.4 and React 19. It provides RESTful APIs for appointment scheduling with concurrency mitigation, integrated digital payments via PayPal REST SDK, automated PDF invoice generation with embedded verification QR codes using iText 7 and ZXing, and clinical record management. The persistence layer runs on MySQL 8.0 with Spring Data JPA and Hibernate ORM.
- **Follow-up**: *Why did you separate the frontend and backend instead of using Spring MVC with Thymeleaf?*
  - *Response*: Decoupling the frontend as a React Single-Page Application enables independent scaling, rapid UI iterations, mobile app client reuse, and offloads client rendering from the backend server.

### Q2: What design patterns did you use in the backend?
- **Simple Explanation**: We used standard Spring patterns like Dependency Injection, Repository pattern, and MVC.
- **Technical Answer**: 
  1. **Inversion of Control & Dependency Injection**: Decoupling components by injecting dependencies using `@Autowired` and Spring IoC container.
  2. **Repository Pattern**: `JpaRepository` abstracts SQL data access away from business services.
  3. **Front Controller Pattern**: Spring MVC's `DispatcherServlet` routes all HTTP traffic to annotated `@RestController` handlers.
  4. **Filter Chain / Interceptor Pattern**: `OncePerRequestFilter` intercepts requests for authentication and CORS validation.
  5. **DTO Pattern**: Decoupling request/response bodies from persistent database entities.
- **Follow-up**: *What is the advantage of using DTOs over exposing JPA entities directly?*
  - *Response*: DTOs prevent accidental over-posting security attacks, avoid circular reference serialization errors with Jackson, and hide internal database table schemas from API consumers.

---

## 2. Core Java & Object-Oriented Principles

### Q3: How do you handle immutability and thread safety in Java?
- **Simple Explanation**: By making variables `final`, avoiding setter methods, and using thread-safe collections.
- **Technical Answer**: In Java, immutability is achieved by declaring classes as `final`, fields as `private final`, not exposing mutable setters, and returning defensive copies of mutable objects. In Spring Boot, Spring singleton beans must be stateless to guarantee thread safety across concurrent Tomcat worker threads.
- **Follow-up**: *What happens if a Spring `@Service` bean holds mutable state in an instance variable?*
  - *Response*: Multiple HTTP threads accessing the same singleton bean will experience race conditions and dirty reads/writes. Mutable state must be scoped to the method stack or stored in thread-safe constructs like `ThreadLocal`.

### Q4: What is the difference between `Comparable` and `Comparator` in Java?
- **Simple Explanation**: `Comparable` gives an object a default sorting method (`compareTo`), while `Comparator` lets you define custom sorting rules from outside.
- **Technical Answer**: `Comparable<T>` is an interface implemented by the domain class itself (`this.compareTo(that)`), providing natural ordering. `Comparator<T>` is a functional interface used to define external or multiple sorting strategies (e.g., `Comparator.comparing(Doctor::getConsultationFee)`).

---

## 3. Spring Boot, Dependency Injection & REST

### Q5: What does `@SpringBootApplication` actually do?
- **Simple Explanation**: It's a 3-in-1 annotation that turns a Java class into a self-contained Spring Boot app.
- **Technical Answer**: `@SpringBootApplication` is a meta-annotation composed of:
  1. `@Configuration`: Marks the class as a source of bean definitions.
  2. `@EnableAutoConfiguration`: Tells Spring Boot to automatically configure beans based on classpath dependencies (e.g., configuring `DataSource` when MySQL driver is detected).
  3. `@ComponentScan`: Scans the current package and sub-packages for `@Component`, `@Service`, `@Repository`, and `@RestController`.

### Q6: How does Spring Boot handle exceptions globally?
- **Simple Explanation**: You write a central class annotated with `@ControllerAdvice` to catch exceptions from all controllers.
- **Technical Answer**: Using `@RestControllerAdvice` (or `@ControllerAdvice`) combined with `@ExceptionHandler(Exception.class)`. When an exception propagates past the controller layer, Spring intercepts it, formats a structured error response (e.g., standard RFC 7807 problem details or custom JSON), and assigns the appropriate HTTP status code.

---

## 4. JPA, Hibernate, SQL & Transactions

### Q7: What is the N+1 select problem in Hibernate, and how do you prevent it?
- **Simple Explanation**: When fetching 100 items causes Hibernate to run 1 query for the list and 100 additional queries for related details.
- **Technical Answer**: If an entity has a lazy-loaded association (`@OneToMany` or `@ManyToOne`), fetching `N` parent entities triggers 1 initial query plus `N` subsequent queries for child associations. We solve it using **JPQL JOIN FETCH** (`@Query("SELECT a FROM Appointment a JOIN FETCH a.doctor")`), Spring Data **`@EntityGraph`**, or batch fetching (`hibernate.default_batch_fetch_size`).

### Q8: What does `@Transactional` do, and what are its propagation levels?
- **Simple Explanation**: It wraps a method in a database transaction, automatically committing if it succeeds or rolling back if a runtime exception occurs.
- **Technical Answer**: `@Transactional` creates a Spring AOP proxy around the method. By default, it opens a connection, sets auto-commit to false, commits on completion, and rolls back on `RuntimeException` or `Error`. Key propagations include `REQUIRED` (joins existing or creates new), `REQUIRES_NEW` (suspends existing and starts independent transaction), and `SUPPORTS`.

---

## 5. Security & Authorization

### Q9: How does JWT authentication work, and why is it stateless?
- **Simple Explanation**: The server gives the user an encrypted, signed token string upon login. The client sends this token in every request header, so the server never needs to store session data in memory.
- **Technical Answer**: A JWT consists of 3 Base64URL-encoded parts: Header, Payload (claims), and Signature. The signature is computed using a secret key with HMAC-SHA256 (`HMAC-SHA256(base64Url(header) + "." + base64Url(payload), secret)`). The server validates the token by recomputing the signature without checking a server-side session store, enabling horizontal scaling across multiple instances.

### Q10: What is the security risk of trusting an `X-User-Id` header?
- **Simple Explanation**: Any user can fake the header in Postman and pretend to be someone else.
- **Technical Answer**: Client-supplied HTTP headers are untrusted input. If controllers identify users via `@RequestHeader("X-User-Id")`, an attacker can forge any patient or doctor ID, leading to Insecure Direct Object Reference (IDOR) vulnerabilities. Instead, user identity must be extracted exclusively from the authenticated principal via `SecurityContextHolder.getContext().getAuthentication().getName()`.

---

## 6. Concurrency & Reliability

### Q11: How do you prevent double-booking of doctor appointments under high concurrent traffic?
- **Simple Explanation**: By using a unique constraint in the database and optimistic or pessimistic locking in code.
- **Technical Answer**: A 3-layered defense:
  1. **Database Constraint**: Add a unique composite index on `(doctor_id, appointment_date)`.
  2. **Pessimistic Locking**: `SELECT ... FOR UPDATE` on the doctor's calendar slot to block concurrent threads.
  3. **Optimistic Locking**: `@Version` column on the slot/appointment entity, where concurrent transactions fail with `OptimisticLockException` and are retried.

### Q12: How do you make a payment callback or webhook idempotent?
- **Simple Explanation**: Make sure processing the same payment message twice does not charge the customer twice or create duplicate receipts.
- **Technical Answer**: We store a unique transaction/order ID from the payment provider (e.g., PayPal `orderId`). When a webhook fires, the handler runs in a transaction: it checks if a completed payment record already exists with that transaction ID. If so, it returns `200 OK` immediately without re-executing business logic.

---

## 7. Additional Technical Interview Questions (Q13 - Q30)

| # | Question | Core Concept Tested |
|---|---|---|
| **13** | What is the difference between JPA and Hibernate? | Specification vs. ORM Implementation. |
| **14** | Why did you choose MySQL over MongoDB for MediNexus? | Relational integrity, ACID compliance, and normalized financial data. |
| **15** | How does Spring Boot's HikariCP connection pool work? | Connection pooling, lifecycle, and thread acquisition latency. |
| **16** | What is CORS, and why is it enforced by the browser? | Same-origin security policy and preflight `OPTIONS` requests. |
| **17** | How does `BCrypt` work, and why is it better than SHA-256 for passwords? | Salt generation, adaptive work factor, resistance to rainbow tables and GPU cracking. |
| **18** | What is the difference between `@Component`, `@Service`, and `@Repository`? | Stereotype annotations and Spring persistence exception translation. |
| **19** | How does Spring manage bean lifecycles? | Instantiation -> Populating properties -> BeanPostProcessor -> `@PostConstruct` -> DisposableBean. |
| **20** | How does Spring Boot Actuator help in production monitoring? | Health checks (`/health`), metrics (`/metrics`), and Prometheus integration. |
| **21** | How does `OncePerRequestFilter` differ from a standard Servlet Filter? | Ensures the filter executes exactly once per dispatch, avoiding duplicate execution on internal forwards. |
| **22** | How did you generate PDF receipts in Java? | Using iText 7 to construct tables, paragraphs, and embed ZXing PNG matrices in byte streams. |
| **23** | What is the difference between Optimistic and Pessimistic Locking? | Conflict assumption, application-level version checking vs. database-level row locks. |
| **24** | How do you scale a Spring Boot application horizontally? | Stateless JWT sessions, external connection pooling, containerization with Docker and Kubernetes. |
| **25** | What is database normalization, and to what normal form is MediNexus normalized? | Eliminating redundancy; tables follow 3NF with single-field primary keys and atomic attributes. |
| **26** | How do you handle lazy initialization exceptions (`LazyInitializationException`)? | Fetch joins, open-session-in-view trade-offs, and service-layer DTO projections. |
| **27** | Why do we use `@PrePersist` and `@PreUpdate` in JPA entities? | Automated auditing of creation and update timestamps without boilerplate service code. |
| **28** | What is the role of Vite in modern React applications compared to Webpack? | Native ES module serving in dev, lightning fast HMR, and Rollup production bundling. |
| **29** | How do you prevent SQL Injection in Spring Boot? | Spring Data JPA parameterized queries and PreparedStatement binding under Hibernate. |
| **30** | If you had 2 weeks to refactor MediNexus, what are the top 3 items you would change? | 1. Replace `X-User-Id` with JWT principal extraction; 2. Enforce DB unique constraints for appointment slots; 3. Hash passwords with BCrypt. |

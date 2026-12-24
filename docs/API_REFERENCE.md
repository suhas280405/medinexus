# MediNexus End-to-End API Reference

This reference provides a verified breakdown of all primary REST API endpoints across the MediNexus platform, based directly on the Spring Boot controller source code.

## 1. Authentication & Session Endpoints (`SimpleAuthController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `POST` | `/auth/register` | Verified | Public | Register new patient account. Stores plain password in current build. |
| `POST` | `/auth/login` | Verified | Public | Patient login. Validates credentials and returns `simple-token-<userId>`. |
| `POST` | `/auth/doctor-login` | Verified | Public | Doctor login. Validates doctor credentials and returns `simple-token-doctor-<doctorId>`. |
| `POST` | `/auth/admin-login` | Verified | Public | Administrator login. Returns `simple-token-admin-<adminId>`. |
| `GET` | `/auth/health` | Verified | Public | Healthcheck probe returning `{"status": "healthy"}`. |

### Payload Example: Register (`/auth/register`)
- **Request**:
  ```json
  {
    "name": "Jane Doe",
    "email": "jane@example.com",
    "password": "Password123",
    "phone": "+1234567890"
  }
  ```
- **Response (`200 OK`)**:
  ```json
  {
    "success": true,
    "message": "Registration successful",
    "userId": 5,
    "fullName": "Jane Doe",
    "email": "jane@example.com",
    "role": "PATIENT",
    "user": {
      "id": 5,
      "name": "Jane Doe",
      "email": "jane@example.com",
      "role": "PATIENT"
    }
  }
  ```

---

## 2. Doctor Endpoints (`DoctorController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `GET` | `/doctors` or `/api/doctors` | Verified | Public / Any | Retrieve list of all doctors. |
| `GET` | `/doctors/{id}` or `/api/doctors/{id}` | Verified | Public / Any | Retrieve single doctor by ID. |
| `GET` | `/doctors/specialization/{specialization}` | Verified | Public / Any | Filter doctors by medical specialization. |
| `POST` | `/doctors` or `/api/doctors` | Verified | Admin | Create a new doctor profile. |
| `PUT` | `/doctors/{id}` or `/api/doctors/{id}` | Verified | Admin / Doctor | Update doctor details (fees, contact, schedule). |
| `DELETE`| `/doctors/{id}` or `/api/doctors/{id}` | Verified | Admin | Remove doctor from system. |

---

## 3. Appointment Endpoints (`SimpleAppointmentController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `GET` | `/appointments/my` | Verified | Patient (`X-User-Id`) | Retrieves current patient's appointments with joined doctor details and payment status. |
| `GET` | `/appointments` | Verified | Admin / Doctor | Retrieves all appointments hospital-wide. |
| `GET` | `/appointments/{id}` | Verified | Any | Fetch single appointment by ID. |
| `POST` | `/appointments` | Verified | Patient (`X-User-Id`) | Book a new appointment. Combines `appointmentDate` + `appointmentTime`. |
| `PUT` | `/appointments/{id}` | Verified | Doctor / Admin | Update appointment date, status, or notes. |
| `PUT` | `/appointments/{id}/status` | Verified | Doctor / Admin | Update appointment status (`SCHEDULED`, `COMPLETED`, `CANCELLED`). |
| `DELETE`| `/appointments/{id}` | Verified | Patient / Admin | Delete/cancel appointment record. |

### Payload Example: Book Appointment (`POST /appointments`)
- **Headers**: `X-User-Id: 5`, `Authorization: Bearer simple-token-5`
- **Request**:
  ```json
  {
    "doctorId": 2,
    "appointmentDate": "2026-10-15",
    "appointmentTime": "14:30",
    "reason": "Routine annual cardiovascular checkup"
  }
  ```
- **Response (`200 OK`)**:
  ```json
  {
    "appointmentId": 12,
    "id": 12,
    "appointmentDate": "2026-10-15T14:30:00",
    "status": "SCHEDULED",
    "notes": "Routine annual cardiovascular checkup",
    "doctorId": 2,
    "doctorName": "Dr. Sarah Connor",
    "doctorSpecialization": "Cardiology",
    "patientId": 5,
    "patientName": "Jane Doe",
    "consultationFee": 500.0,
    "paymentStatus": "PENDING",
    "isPaid": false
  }
  ```

---

## 4. Payment & PayPal Endpoints (`SimplePayPalController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `POST` | `/paypal/create` | Verified | Patient (`X-User-Id`) | Initiates payment with PayPal REST SDK or simulated checkout. Returns approval URL. |
| `POST` | `/paypal/execute` | Verified | Patient (`X-User-Id`) | Executes approved PayPal payment using `paymentId` and `PayerID`. Marks payment `COMPLETED`. |
| `GET` | `/paypal/status/{paymentId}`| Verified | Patient / Admin | Checks status of a payment. |
| `POST` | `/paypal/simulated-complete/{id}` | Verified | Test / Dev | Simulates immediate checkout completion without hitting PayPal servers. |

### Payload Example: Create Payment (`POST /paypal/create`)
- **Request**:
  ```json
  {
    "appointmentId": 12,
    "amount": 500.00
  }
  ```
- **Response (`200 OK`)**:
  ```json
  {
    "success": true,
    "paymentId": 8,
    "approvalUrl": "https://www.sandbox.paypal.com/cgi-bin/webscr?cmd=_express-checkout&token=EC-XXXXX",
    "paypalPaymentId": "PAYID-XXXXX"
  }
  ```

---

## 5. Receipt & Invoicing Endpoints (`ReceiptController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `POST` | `/payments/{paymentId}/generate-receipt` | Verified | Patient / Admin | Generates receipt record, QR code verification string, and receipt number. |
| `GET` | `/payments/receipt/{paymentId}` | Verified | Patient / Admin | Retrieves receipt JSON metadata. |
| `GET` | `/payments/receipt/user/{userId}` | Verified | Patient (`X-User-Id`) | Retrieves all receipts belonging to a user. |
| `GET` | `/payments/receipt/{paymentId}/download-pdf`| Verified | Any / Patient | Generates and downloads binary iText PDF receipt with embedded QR code. |
| `GET` | `/payments/receipt/{paymentId}/qr-code` | Verified | Any | Returns raw PNG byte stream of the receipt verification QR code. |

---

## 6. Medical Records Endpoints (`SimpleMedicalRecordController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `GET` | `/medical-records` | Verified | Doctor / Admin | List all medical records in hospital. |
| `GET` | `/medical-records/{id}` | Verified | Doctor / Admin | Retrieve a specific medical record. |
| `GET` | `/medical-records/patient/{patientId}` | Verified | Patient / Doctor | Retrieve medical records for a specific patient, ordered by date descending. |
| `GET` | `/medical-records/doctor/{doctorId}` | Verified | Doctor | Retrieve all records authored by a specific doctor. |
| `POST` | `/medical-records` | Verified | Doctor (`X-User-Id`) | Create new clinical record (Diagnosis, Treatment, Rx, Notes). |
| `PUT` | `/medical-records/{id}` | Verified | Doctor | Update existing diagnosis and clinical notes. |
| `DELETE`| `/medical-records/{id}` | Verified | Doctor / Admin | Delete a medical record. |

---

## 7. Admin & Analytics Endpoints (`AdminController.java`, `SimpleReportsController.java`)

| Method | Endpoint | Verification Status | Auth / Role | Description |
|---|---|---|---|---|
| `GET` | `/api/admin/dashboard` | Verified | Admin | Returns aggregate counts: total doctors, total patients, total appointments, total revenue. |
| `GET` | `/api/admin/doctors` | Verified | Admin | List doctors with administrative metrics. |
| `POST` | `/api/admin/doctors` | Verified | Admin | Register a new doctor. |
| `GET` | `/reports/revenue` | Verified | Admin | Revenue breakdown across days and months. |
| `GET` | `/reports/export/csv` | Verified | Admin | Downloads CSV spreadsheet of hospital analytics. |
| `GET` | `/reports/export/pdf` | Verified | Admin | Downloads formatted PDF report of hospital performance. |

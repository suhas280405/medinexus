package com.mediway.backend.reporting;

import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.mediway.backend.billing.BillingDtos.PaymentResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordResponse;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.scheduling.AppointmentDtos.AppointmentResponse;
import com.mediway.backend.scheduling.AppointmentService;
import com.mediway.backend.identity.AccountPrincipal;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportingService {
    private final AppointmentRepository appointments;
    private final MedicalRecordRepository medicalRecords;
    private final PaymentRepository payments;
    private final UserRepository users;
    private final DoctorRepository doctors;
    private final AppointmentService appointmentService;

    public ReportingService(
            AppointmentRepository appointments,
            MedicalRecordRepository medicalRecords,
            PaymentRepository payments,
            UserRepository users,
            DoctorRepository doctors,
            AppointmentService appointmentService) {
        this.appointments = appointments;
        this.medicalRecords = medicalRecords;
        this.payments = payments;
        this.users = users;
        this.doctors = doctors;
        this.appointmentService = appointmentService;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getDashboardStats() {
        Map<String, Object> stats = new HashMap<>();

        long patientsCount = users.count();
        long doctorsCount = doctors.count();
        long appointmentsCount = appointments.count();
        stats.put("patientsCount", patientsCount);
        stats.put("doctorsCount", doctorsCount);
        stats.put("appointmentsCount", appointmentsCount);

        Map<String, Long> paymentsByStatus = new HashMap<>();
        paymentsByStatus.put("pending", payments.countByStatus(Payment.Status.PENDING));
        paymentsByStatus.put("completed", payments.countByStatus(Payment.Status.COMPLETED));
        paymentsByStatus.put("failed", payments.countByStatus(Payment.Status.FAILED));
        stats.put("paymentsByStatus", paymentsByStatus);

        List<Map<String, Object>> apptByDeptList = new ArrayList<>();
        for (Object[] row : appointments.countAppointmentsBySpecialization()) {
            apptByDeptList.add(Map.of(
                    "department", row[0] != null ? row[0].toString() : "Unknown",
                    "count", ((Number) row[1]).longValue()));
        }
        stats.put("appointmentsByDepartment", apptByDeptList);

        List<Map<String, Object>> monthlyRevenue = new ArrayList<>();
        for (Object[] row : payments.sumCompletedRevenueByMonth()) {
            monthlyRevenue.add(Map.of(
                    "month", String.valueOf(row[0]),
                    "revenue", toBigDecimal(row[1])));
        }
        stats.put("monthlyRevenue", monthlyRevenue);

        stats.put("usersByStatus", Map.of(
                "active", patientsCount + doctorsCount,
                "inactive", 0L));

        LocalDate today = LocalDate.now();
        LocalDateTime thirtyDaysAgo = today.minusDays(29).atStartOfDay();

        Map<String, Long> apptByDay = toDateCountMap(appointments.countDailyAppointmentsSince(thirtyDaysAgo));
        List<Map<String, Object>> dailyAppointments = new ArrayList<>();
        for (int i = 29; i >= 0; i--) {
            String day = today.minusDays(i).toString();
            dailyAppointments.add(Map.of("date", day, "count", apptByDay.getOrDefault(day, 0L)));
        }
        stats.put("dailyAppointments", dailyAppointments);

        List<Map<String, Object>> topPayingPatients = new ArrayList<>();
        for (Object[] row : payments.sumCompletedRevenueByPatient()) {
            topPayingPatients.add(Map.of(
                    "patientId", ((Number) row[0]).longValue(),
                    "totalPaid", toBigDecimal(row[1]).doubleValue()));
        }
        stats.put("topPayingPatients", topPayingPatients);

        List<Map<String, Object>> revenueByDoctor = new ArrayList<>();
        for (Object[] row : payments.sumCompletedRevenueByDoctor()) {
            revenueByDoctor.add(Map.of(
                    "doctorId", ((Number) row[0]).longValue(),
                    "revenue", toBigDecimal(row[1]).doubleValue()));
        }
        stats.put("revenueByDoctor", revenueByDoctor);

        Map<String, Long> pendingByDay = toDateCountMap(payments.countPendingPaymentsSince(thirtyDaysAgo));
        List<Map<String, Object>> pendingPaymentsOverTime = new ArrayList<>();
        for (int i = 29; i >= 0; i--) {
            String day = today.minusDays(i).toString();
            pendingPaymentsOverTime.add(Map.of("date", day, "pendingCount", pendingByDay.getOrDefault(day, 0L)));
        }
        stats.put("pendingPaymentsOverTime", pendingPaymentsOverTime);

        return stats;
    }

    @Transactional(readOnly = true)
    public byte[] generateCsvSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Type,Count\n");
        sb.append("Patients,").append(users.count()).append('\n');
        sb.append("Doctors,").append(doctors.count()).append('\n');
        sb.append("Appointments,").append(appointments.count()).append('\n');
        sb.append("MedicalRecords,").append(medicalRecords.count()).append('\n');
        sb.append("Payments,").append(payments.count()).append('\n');
        sb.append("AppointmentsScheduled,").append(appointments.countByStatus(Appointment.Status.SCHEDULED)).append('\n');
        sb.append("AppointmentsCompleted,").append(appointments.countByStatus(Appointment.Status.COMPLETED)).append('\n');
        sb.append("AppointmentsCancelled,").append(appointments.countByStatus(Appointment.Status.CANCELLED)).append('\n');
        sb.append("PaymentsPending,").append(payments.countByStatus(Payment.Status.PENDING)).append('\n');
        sb.append("PaymentsCompleted,").append(payments.countByStatus(Payment.Status.COMPLETED)).append('\n');
        sb.append("PaymentsFailed,").append(payments.countByStatus(Payment.Status.FAILED)).append('\n');
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public byte[] generatePdfSummary() {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            PdfWriter writer = new PdfWriter(baos);
            PdfDocument pdfDoc = new PdfDocument(writer);
            Document document = new Document(pdfDoc);
            document.add(new Paragraph("Hospital Report Summary").setBold().setFontSize(16));
            document.add(new Paragraph(" "));

            document.add(new Paragraph("Patients: " + users.count()));
            document.add(new Paragraph("Doctors: " + doctors.count()));
            document.add(new Paragraph("Appointments: " + appointments.count()));
            document.add(new Paragraph("Medical Records: " + medicalRecords.count()));
            document.add(new Paragraph("Payments: " + payments.count()));
            document.add(new Paragraph(" "));
            document.add(new Paragraph("Appointments Scheduled: " + appointments.countByStatus(Appointment.Status.SCHEDULED)));
            document.add(new Paragraph("Appointments Completed: " + appointments.countByStatus(Appointment.Status.COMPLETED)));
            document.add(new Paragraph("Appointments Cancelled: " + appointments.countByStatus(Appointment.Status.CANCELLED)));
            document.add(new Paragraph("Payments Pending: " + payments.countByStatus(Payment.Status.PENDING)));
            document.add(new Paragraph("Payments Completed: " + payments.countByStatus(Payment.Status.COMPLETED)));
            document.add(new Paragraph("Payments Failed: " + payments.countByStatus(Payment.Status.FAILED)));
            document.add(new Paragraph(" "));

            document.add(new Paragraph("Monthly Revenue").setBold());
            Table revenueTable = new Table(2);
            revenueTable.addHeaderCell("Month");
            revenueTable.addHeaderCell("Revenue");
            for (Object[] row : payments.sumCompletedRevenueByMonth()) {
                revenueTable.addCell(String.valueOf(row[0]));
                revenueTable.addCell(toBigDecimal(row[1]).toPlainString());
            }
            document.add(revenueTable);
            document.add(new Paragraph(" "));

            document.add(new Paragraph("Appointments by Department").setBold());
            Table deptTable = new Table(2);
            deptTable.addHeaderCell("Department");
            deptTable.addHeaderCell("Appointments");
            for (Object[] row : appointments.countAppointmentsBySpecialization()) {
                deptTable.addCell(row[0] != null ? row[0].toString() : "Unknown");
                deptTable.addCell(String.valueOf(((Number) row[1]).longValue()));
            }
            document.add(deptTable);

            document.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate PDF report summary", e);
        }
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listAllMedicalRecords() {
        return medicalRecords.findAll().stream().map(MedicalRecordResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listPatientMedicalRecords(Long patientId) {
        return medicalRecords.findByPatientIdOrderByRecordDateDesc(patientId).stream()
                .map(MedicalRecordResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> listAllAppointments(AccountPrincipal admin) {
        return appointmentService.listForCaller(admin);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> listAllPayments() {
        return payments.findAll().stream().map(PaymentResponse::from).toList();
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        return BigDecimal.ZERO;
    }

    private static Map<String, Long> toDateCountMap(List<Object[]> rows) {
        Map<String, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            if (row[0] != null) {
                map.put(row[0].toString(), ((Number) row[1]).longValue());
            }
        }
        return map;
    }
}

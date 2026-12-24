package com.mediway.backend.reporting;

import com.mediway.backend.billing.BillingDtos.PaymentResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordResponse;
import com.mediway.backend.scheduling.AppointmentDtos.AppointmentResponse;
import com.mediway.backend.security.AccessPolicy;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class ReportingController {
    private final ReportingService reporting;
    private final AccessPolicy access;

    public ReportingController(ReportingService reporting, AccessPolicy access) {
        this.reporting = reporting;
        this.access = access;
    }

    @GetMapping({"/reports/dashboard", "/api/v1/reports/dashboard"})
    public Map<String, Object> dashboard() {
        return reporting.getDashboardStats();
    }

    @GetMapping({"/reports/summary/csv", "/admin/reports/summary/csv", "/api/v1/reports/summary/csv"})
    public ResponseEntity<byte[]> csvSummary() {
        byte[] csv = reporting.generateCsvSummary();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=report_summary.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }

    @GetMapping({"/reports/summary/pdf", "/admin/reports/summary/pdf", "/api/v1/reports/summary/pdf"})
    public ResponseEntity<byte[]> pdfSummary() {
        byte[] pdf = reporting.generatePdfSummary();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=report_summary.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping({"/reports/medical-records", "/api/v1/reports/medical-records"})
    public List<MedicalRecordResponse> medicalRecords() {
        return reporting.listAllMedicalRecords();
    }

    @GetMapping({"/reports/medical-records/patient/{patientId}", "/api/v1/reports/medical-records/patient/{patientId}"})
    public List<MedicalRecordResponse> patientMedicalRecords(@PathVariable Long patientId) {
        return reporting.listPatientMedicalRecords(patientId);
    }

    @GetMapping({"/reports/appointments", "/api/v1/reports/appointments"})
    public List<AppointmentResponse> appointments(Authentication auth) {
        return reporting.listAllAppointments(access.caller(auth));
    }

    @GetMapping({"/reports/payments", "/api/v1/reports/payments"})
    public List<PaymentResponse> payments() {
        return reporting.listAllPayments();
    }
}

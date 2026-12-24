package com.mediway.backend.billing;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Image;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.HorizontalAlignment;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.mediway.backend.audit.AuditService;
import com.mediway.backend.billing.BillingDtos.ReceiptGenerationResponse;
import com.mediway.backend.billing.BillingDtos.ReceiptResponse;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.entity.Receipt;
import com.mediway.backend.entity.User;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.DoctorRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.ReceiptRepository;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.security.AccessPolicy;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReceiptService {
    private final ReceiptRepository receipts;
    private final PaymentRepository payments;
    private final UserRepository patients;
    private final AppointmentRepository appointments;
    private final DoctorRepository doctors;
    private final AuditService audit;
    private final AccessPolicy access;

    public ReceiptService(
            ReceiptRepository receipts,
            PaymentRepository payments,
            UserRepository patients,
            AppointmentRepository appointments,
            DoctorRepository doctors,
            AuditService audit,
            AccessPolicy access) {
        this.receipts = receipts;
        this.payments = payments;
        this.patients = patients;
        this.appointments = appointments;
        this.doctors = doctors;
        this.audit = audit;
        this.access = access;
    }

    @Transactional
    public ReceiptGenerationResponse generateReceipt(AccountPrincipal caller, Long paymentId) {
        Optional<Receipt> existingOpt = receipts.findByPaymentId(paymentId);
        if (existingOpt.isPresent()) {
            Receipt existing = existingOpt.get();
            access.require(access.admin(caller) || existing.getUserId().equals(caller.profileId()));
            return new ReceiptGenerationResponse(true, "Receipt already exists", ReceiptResponse.from(existing));
        }

        Payment payment = payments.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Payment not found"));
        access.require(access.admin(caller) || payment.getUserId().equals(caller.profileId()));

        if (payment.getStatus() != Payment.Status.COMPLETED) {
            throw new IllegalArgumentException("Cannot generate receipt for non-completed payment");
        }

        ReceiptResponse response = ensureReceiptForCompletedPayment(caller, payment);
        return new ReceiptGenerationResponse(true, "Receipt generated successfully", response);
    }

    @Transactional
    public ReceiptResponse ensureReceiptForCompletedPayment(AccountPrincipal actor, Payment payment) {
        Optional<Receipt> existingOpt = receipts.findByPaymentId(payment.getId());
        if (existingOpt.isPresent()) {
            return ReceiptResponse.from(existingOpt.get());
        }
        User user = patients.findById(payment.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("Related data not found"));
        Appointment appointment = appointments.findById(payment.getAppointmentId())
                .orElseThrow(() -> new IllegalArgumentException("Related data not found"));

        String doctorName = appointment.getDoctorId() != null
                ? doctors.findById(appointment.getDoctorId()).map(Doctor::getName).orElse("Unknown Doctor")
                : "Unknown Doctor";

        Payment.ProviderMode mode = payment.getProviderMode() != null
                ? payment.getProviderMode()
                : Payment.ProviderMode.SIMULATED;
        boolean confirmed = Boolean.TRUE.equals(payment.getProviderConfirmed());
        String currency = payment.getCurrency() != null ? payment.getCurrency() : "USD";

        Receipt receipt = new Receipt();
        receipt.setPaymentId(payment.getId());
        receipt.setUserId(payment.getUserId());
        receipt.setAppointmentId(payment.getAppointmentId());
        receipt.setAmount(payment.getAmount());
        receipt.setCurrency(currency);
        receipt.setProviderMode(mode);
        receipt.setProviderConfirmed(confirmed);
        receipt.setPaymentMethod(payment.getPaymentMethod());
        receipt.setTransactionId(payment.getTransactionId());
        receipt.setPatientName(user.getName());
        receipt.setPatientEmail(user.getEmail());
        receipt.setDoctorName(doctorName);
        receipt.setServiceDescription(mode == Payment.ProviderMode.SIMULATED
                ? "Medical Consultation - " + appointment.getStatus() + " (Development Simulation)"
                : "Medical Consultation - " + appointment.getStatus());

        Receipt saved = receipts.save(receipt);
        String prefix = mode == Payment.ProviderMode.SIMULATED ? "MEDIWAY-SIM-RECEIPT" : "MEDIWAY-RECEIPT";
        String qrData = String.format("%s:%s:%s %.2f:%s",
                prefix, saved.getReceiptNumber(), currency, saved.getAmount().doubleValue(), user.getName());
        saved.setQrCode(qrData);
        saved = receipts.save(saved);

        audit.record(actor, "RECEIPT_GENERATED", "RECEIPT", saved.getId(), "SUCCESS",
                "paymentId=" + payment.getId() + ",mode=" + mode + ",currency=" + currency);
        return ReceiptResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public ReceiptResponse getReceiptByPayment(AccountPrincipal caller, Long paymentId) {
        Receipt receipt = receipts.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.require(access.admin(caller) || receipt.getUserId().equals(caller.profileId()));
        return ReceiptResponse.from(receipt);
    }

    @Transactional(readOnly = true)
    public ReceiptResponse getReceiptByNumber(AccountPrincipal caller, String receiptNumber) {
        Receipt receipt = receipts.findByReceiptNumber(receiptNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.require(access.admin(caller) || receipt.getUserId().equals(caller.profileId()));
        return ReceiptResponse.from(receipt);
    }

    @Transactional(readOnly = true)
    public List<ReceiptResponse> getMyReceipts(AccountPrincipal caller) {
        return receipts.findByUserIdOrderByIssueDateDesc(caller.profileId()).stream()
                .map(ReceiptResponse::from)
                .toList();
    }

    @Transactional
    public byte[] downloadReceiptPdf(AccountPrincipal caller, String receiptNumber) {
        Receipt receipt = receipts.findByReceiptNumber(receiptNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.require(access.admin(caller) || receipt.getUserId().equals(caller.profileId()));
        try {
            byte[] pdf = renderPdf(receipt);
            audit.record(caller, "RECEIPT_DOWNLOADED", "RECEIPT", receipt.getId(), "SUCCESS",
                    "paymentId=" + receipt.getPaymentId());
            return pdf;
        } catch (IOException | WriterException e) {
            throw new IllegalStateException("Failed to generate receipt PDF", e);
        }
    }

    private byte[] renderPdf(Receipt receipt) throws IOException, WriterException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfWriter writer = new PdfWriter(baos);
        PdfDocument pdf = new PdfDocument(writer);
        Document document = new Document(pdf);

        document.add(new Paragraph("MEDIWAY HEALTH CENTER")
                .setTextAlignment(TextAlignment.CENTER)
                .setFontSize(20)
                .setBold());
        document.add(new Paragraph("Medical Payment Receipt")
                .setTextAlignment(TextAlignment.CENTER)
                .setFontSize(14)
                .setMarginBottom(12));

        if (receipt.getProviderMode() == Payment.ProviderMode.SIMULATED
                || !Boolean.TRUE.equals(receipt.getProviderConfirmed())) {
            document.add(new Paragraph("DEVELOPMENT SIMULATION - NOT A PROVIDER-CONFIRMED PAYMENT")
                    .setTextAlignment(TextAlignment.CENTER)
                    .setFontSize(10)
                    .setBold()
                    .setMarginBottom(12));
        }

        String currency = receipt.getCurrency() != null ? receipt.getCurrency() : "USD";
        Table table = new Table(UnitValue.createPercentArray(new float[]{3, 7}));
        table.setWidth(UnitValue.createPercentValue(100));
        addTableRow(table, "Receipt Number:", receipt.getReceiptNumber());
        addTableRow(table, "Issue Date:", receipt.getIssueDate().format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm")));
        addTableRow(table, "Patient Name:", receipt.getPatientName());
        addTableRow(table, "Patient Email:", receipt.getPatientEmail());
        addTableRow(table, "Doctor:", receipt.getDoctorName());
        addTableRow(table, "Service:", receipt.getServiceDescription());
        addTableRow(table, "Amount:", currency + " " + receipt.getAmount());
        addTableRow(table, "Payment Mode:", receipt.getProviderMode() != null ? receipt.getProviderMode().name() : "SIMULATED");
        addTableRow(table, "Payment Method:", receipt.getPaymentMethod());
        addTableRow(table, "Transaction ID:", receipt.getTransactionId());
        document.add(table);

        if (receipt.getQrCode() != null) {
            byte[] qrCodeImage = generateQrCodeImage(receipt.getQrCode());
            Image qrImage = new Image(ImageDataFactory.create(qrCodeImage));
            qrImage.setWidth(100);
            qrImage.setHeight(100);
            document.add(new Paragraph("\n"));
            document.add(new Paragraph("Scan for verification:")
                    .setTextAlignment(TextAlignment.CENTER)
                    .setFontSize(10));
            document.add(qrImage.setHorizontalAlignment(HorizontalAlignment.CENTER));
        }

        document.add(new Paragraph("\nThank you for choosing MediWay Health Center!")
                .setTextAlignment(TextAlignment.CENTER)
                .setFontSize(10)
                .setMarginTop(20));
        document.add(new Paragraph("For any queries, please contact us at support@mediway.com")
                .setTextAlignment(TextAlignment.CENTER)
                .setFontSize(8));

        document.close();
        return baos.toByteArray();
    }

    private void addTableRow(Table table, String label, String value) {
        table.addCell(new Cell().add(new Paragraph(label).setBold()));
        table.addCell(new Cell().add(new Paragraph(value != null ? value : "N/A")));
    }

    private byte[] generateQrCodeImage(String data) throws WriterException, IOException {
        QRCodeWriter qrCodeWriter = new QRCodeWriter();
        BitMatrix bitMatrix = qrCodeWriter.encode(data, BarcodeFormat.QR_CODE, 200, 200);
        ByteArrayOutputStream pngOutputStream = new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(bitMatrix, "PNG", pngOutputStream);
        return pngOutputStream.toByteArray();
    }
}

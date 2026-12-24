package com.mediway.backend.billing;

import com.mediway.backend.entity.Payment;
import com.mediway.backend.entity.Receipt;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class BillingDtos {
    private BillingDtos() { }

    public record CreatePaymentRequest(@NotNull Long appointmentId) { }

    public record ExecutePaymentRequest(@NotBlank String paymentId, String payerId) { }

    public record ExecuteTokenPaymentRequest(@NotBlank String token, String payerId) { }

    public record CancelPaymentRequest(@NotNull Long paymentId) { }

    public record PaymentActionResponse(
            boolean success,
            String message,
            Long paymentId,
            Long appointmentId,
            String approvalUrl) { }

    public record PaymentResponse(
            Long id,
            Long userId,
            Long appointmentId,
            BigDecimal amount,
            Payment.Status status,
            String paymentMethod,
            String transactionId,
            String paypalPaymentId,
            LocalDateTime paymentDate) {
        public static PaymentResponse from(Payment payment) {
            return new PaymentResponse(
                    payment.getId(),
                    payment.getUserId(),
                    payment.getAppointmentId(),
                    payment.getAmount(),
                    payment.getStatus(),
                    payment.getPaymentMethod(),
                    payment.getTransactionId(),
                    payment.getPaypalPaymentId(),
                    payment.getPaymentDate());
        }
    }

    public record ReceiptResponse(
            Long id,
            String receiptNumber,
            Long paymentId,
            Long userId,
            Long appointmentId,
            BigDecimal amount,
            String paymentMethod,
            String transactionId,
            String patientName,
            String patientEmail,
            String doctorName,
            String serviceDescription,
            LocalDateTime issueDate,
            String qrCode) {
        public static ReceiptResponse from(Receipt receipt) {
            return new ReceiptResponse(
                    receipt.getId(),
                    receipt.getReceiptNumber(),
                    receipt.getPaymentId(),
                    receipt.getUserId(),
                    receipt.getAppointmentId(),
                    receipt.getAmount(),
                    receipt.getPaymentMethod(),
                    receipt.getTransactionId(),
                    receipt.getPatientName(),
                    receipt.getPatientEmail(),
                    receipt.getDoctorName(),
                    receipt.getServiceDescription(),
                    receipt.getIssueDate(),
                    receipt.getQrCode());
        }
    }

    public record ReceiptGenerationResponse(
            boolean success,
            String message,
            ReceiptResponse receipt) { }
}

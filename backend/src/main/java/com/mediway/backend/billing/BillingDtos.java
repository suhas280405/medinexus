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
            String approvalUrl,
            BigDecimal amount,
            String currency,
            Payment.ProviderMode providerMode,
            boolean simulated,
            boolean providerConfirmed,
            Payment.Status status,
            Payment.ReconciliationStatus reconciliationStatus,
            String receiptNumber) {
        public PaymentActionResponse(
                boolean success,
                String message,
                Long paymentId,
                Long appointmentId,
                String approvalUrl) {
            this(success, message, paymentId, appointmentId, approvalUrl,
                    null, "USD", Payment.ProviderMode.SIMULATED, true, false, null, null, null);
        }
    }

    public record PaymentResponse(
            Long id,
            Long userId,
            Long appointmentId,
            BigDecimal amount,
            String currency,
            Payment.Status status,
            Payment.ProviderMode providerMode,
            boolean simulated,
            boolean providerConfirmed,
            Payment.ReconciliationStatus reconciliationStatus,
            String paymentMethod,
            String transactionId,
            String paypalPaymentId,
            String failureReason,
            LocalDateTime paymentDate) {
        public static PaymentResponse from(Payment payment) {
            Payment.ProviderMode mode = payment.getProviderMode() != null
                    ? payment.getProviderMode()
                    : Payment.ProviderMode.SIMULATED;
            return new PaymentResponse(
                    payment.getId(),
                    payment.getUserId(),
                    payment.getAppointmentId(),
                    payment.getAmount(),
                    payment.getCurrency() != null ? payment.getCurrency() : "USD",
                    payment.getStatus(),
                    mode,
                    mode == Payment.ProviderMode.SIMULATED,
                    Boolean.TRUE.equals(payment.getProviderConfirmed()),
                    payment.getReconciliationStatus() != null
                            ? payment.getReconciliationStatus()
                            : Payment.ReconciliationStatus.NONE,
                    payment.getPaymentMethod(),
                    payment.getTransactionId(),
                    payment.getPaypalPaymentId(),
                    payment.getFailureReason(),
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
            String currency,
            Payment.ProviderMode providerMode,
            boolean simulated,
            boolean providerConfirmed,
            String paymentMethod,
            String transactionId,
            String patientName,
            String patientEmail,
            String doctorName,
            String serviceDescription,
            LocalDateTime issueDate,
            String qrCode) {
        public static ReceiptResponse from(Receipt receipt) {
            Payment.ProviderMode mode = receipt.getProviderMode() != null
                    ? receipt.getProviderMode()
                    : Payment.ProviderMode.SIMULATED;
            return new ReceiptResponse(
                    receipt.getId(),
                    receipt.getReceiptNumber(),
                    receipt.getPaymentId(),
                    receipt.getUserId(),
                    receipt.getAppointmentId(),
                    receipt.getAmount(),
                    receipt.getCurrency() != null ? receipt.getCurrency() : "USD",
                    mode,
                    mode == Payment.ProviderMode.SIMULATED,
                    Boolean.TRUE.equals(receipt.getProviderConfirmed()),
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

    public record ReconciliationSummaryResponse(
            int pendingFound,
            int reconciled,
            int failed) { }
}

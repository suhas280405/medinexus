package com.mediway.backend.billing;

import com.mediway.backend.billing.BillingDtos.CancelPaymentRequest;
import com.mediway.backend.billing.BillingDtos.CreatePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecutePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecuteTokenPaymentRequest;
import com.mediway.backend.billing.BillingDtos.PaymentActionResponse;
import com.mediway.backend.billing.BillingDtos.PaymentResponse;
import com.mediway.backend.billing.BillingDtos.ReceiptResponse;
import com.mediway.backend.billing.BillingDtos.ReconciliationSummaryResponse;
import com.mediway.backend.billing.BillingTransactionCoordinator.FinalizedPayment;
import com.mediway.backend.billing.BillingTransactionCoordinator.PreparedExecution;
import com.mediway.backend.billing.BillingTransactionCoordinator.PreparedPendingPayment;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.repository.ReceiptRepository;
import com.mediway.backend.security.AccessPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BillingService {
    private static final BigDecimal DEFAULT_CONSULTATION_FEE = new BigDecimal("500.00");

    private final PaymentRepository payments;
    private final ReceiptRepository receiptRepository;
    private final PaymentGateway paymentGateway;
    private final BillingTransactionCoordinator coordinator;
    private final Environment environment;
    private final AccessPolicy access;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl = "http://localhost:5173";

    @Value("${paypal.use-simulated-checkout:true}")
    private boolean useSimulatedCheckout = true;

    @Value("${app.billing.consultation-fee:500.00}")
    private BigDecimal consultationFee = DEFAULT_CONSULTATION_FEE;

    @Value("${app.billing.currency:USD}")
    private String billingCurrency = "USD";

    public BillingService(
            PaymentRepository payments,
            ReceiptRepository receiptRepository,
            PaymentGateway paymentGateway,
            BillingTransactionCoordinator coordinator,
            Environment environment,
            AccessPolicy access) {
        this.payments = payments;
        this.receiptRepository = receiptRepository;
        this.paymentGateway = paymentGateway;
        this.coordinator = coordinator;
        this.environment = environment;
        this.access = access;
    }

    public PaymentActionResponse createPayment(AccountPrincipal caller, CreatePaymentRequest request) {
        Payment.ProviderMode mode = isSimulatedModeAllowed()
                ? Payment.ProviderMode.SIMULATED
                : Payment.ProviderMode.PAYPAL_SANDBOX;
        BigDecimal serverAmount = normalizedFee();
        String serverCurrency = normalizedCurrency();

        PreparedPendingPayment prepared = coordinator.preparePendingPayment(
                caller, request.appointmentId(), serverAmount, serverCurrency, mode);
        Payment payment = prepared.payment();

        String approvalUrl;
        if (mode == Payment.ProviderMode.SIMULATED) {
            if (!prepared.alreadyInitialized()) {
                coordinator.attachProviderReference(payment.getId(), "SIM-" + payment.getId());
            }
            approvalUrl = generateSimulatedApprovalUrl(payment.getId());
        } else {
            try {
                PaymentGateway.CreatedCheckout created = paymentGateway.createSandboxPayment(
                        request.appointmentId(), serverAmount, serverCurrency, frontendUrl);
                coordinator.attachProviderReference(payment.getId(), created.providerPaymentId());
                approvalUrl = created.approvalUrl();
            } catch (BillingIntegrationException ex) {
                coordinator.markProviderFailed(caller, payment.getId(), ex.getMessage());
                throw ex;
            }
        }

        return new PaymentActionResponse(
                true,
                mode == Payment.ProviderMode.SIMULATED
                        ? "Simulated development payment created (not a real payment)"
                        : "Sandbox payment created successfully",
                payment.getId(),
                payment.getAppointmentId(),
                approvalUrl,
                serverAmount,
                serverCurrency,
                mode,
                mode == Payment.ProviderMode.SIMULATED,
                false,
                Payment.Status.PENDING,
                Payment.ReconciliationStatus.NONE,
                null);
    }

    public PaymentActionResponse executePayment(AccountPrincipal caller, ExecutePaymentRequest request) {
        PreparedExecution prepared = coordinator.prepareExecution(caller, request.paymentId(), false);
        return completePreparedExecution(caller, prepared, request.payerId());
    }

    public PaymentActionResponse executePaymentByToken(AccountPrincipal caller, ExecuteTokenPaymentRequest request) {
        PreparedExecution prepared = coordinator.prepareExecution(caller, request.token(), true);
        return completePreparedExecution(caller, prepared, request.payerId());
    }

    public PaymentActionResponse reconcilePayment(AccountPrincipal caller, Long paymentId) {
        Payment payment = payments.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!access.admin(caller)) {
            access.require(payment.getUserId().equals(caller.profileId()));
        }
        FinalizedPayment finalized = coordinator.finalizeLocalCompletionAndReceipt(
                caller, paymentId, "PAYMENT_RECONCILED");
        return toActionResponse("Payment reconciled and receipt confirmed.", finalized.payment(), finalized.receipt());
    }

    public ReconciliationSummaryResponse reconcilePendingPayments(AccountPrincipal admin) {
        access.require(access.admin(admin));
        List<Payment> pending = payments.findByReconciliationStatus(
                Payment.ReconciliationStatus.PROVIDER_CAPTURED_LOCAL_PENDING);
        int reconciled = 0;
        int failed = 0;
        for (Payment p : pending) {
            try {
                coordinator.finalizeLocalCompletionAndReceipt(admin, p.getId(), "PAYMENT_RECONCILED");
                reconciled++;
            } catch (RuntimeException ex) {
                failed++;
            }
        }
        return new ReconciliationSummaryResponse(pending.size(), reconciled, failed);
    }

    public PaymentActionResponse cancelPayment(AccountPrincipal caller, CancelPaymentRequest request) {
        Payment saved = coordinator.cancelPendingPayment(caller, request.paymentId());
        return new PaymentActionResponse(
                true,
                "Payment cancelled",
                saved.getId(),
                saved.getAppointmentId(),
                null,
                saved.getAmount(),
                saved.getCurrency(),
                saved.getProviderMode(),
                saved.getProviderMode() == Payment.ProviderMode.SIMULATED,
                Boolean.TRUE.equals(saved.getProviderConfirmed()),
                saved.getStatus(),
                saved.getReconciliationStatus(),
                null);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getMyPayments(AccountPrincipal caller) {
        return payments.findByUserIdOrderByPaymentDateDesc(caller.profileId()).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getMyCompletedPayments(AccountPrincipal caller) {
        return payments.findByUserIdOrderByPaymentDateDesc(caller.profileId()).stream()
                .filter(p -> p.getStatus() == Payment.Status.COMPLETED)
                .map(PaymentResponse::from)
                .toList();
    }

    public boolean isSimulatedModeAllowed() {
        if (!useSimulatedCheckout) {
            return false;
        }
        if (environment == null) {
            return true;
        }
        return !environment.acceptsProfiles(Profiles.of("prod", "production", "staging", "deployed"));
    }

    private PaymentActionResponse completePreparedExecution(
            AccountPrincipal caller, PreparedExecution prepared, String payerId) {
        Payment payment = prepared.payment();
        if (prepared.alreadyCompleted()) {
            ReceiptResponse existingReceipt = receiptRepository.findByPaymentId(payment.getId())
                    .map(ReceiptResponse::from)
                    .orElse(null);
            return toActionResponse("Payment already confirmed", payment, existingReceipt);
        }

        if (!prepared.providerAlreadyCaptured()) {
            Payment.ProviderMode mode = payment.getProviderMode() != null
                    ? payment.getProviderMode()
                    : Payment.ProviderMode.SIMULATED;
            String transactionId;
            boolean confirmed;
            if (mode == Payment.ProviderMode.SIMULATED) {
                if (!isSimulatedModeAllowed()) {
                    coordinator.markProviderFailed(caller, payment.getId(),
                            "Simulated payments are disabled in deployed environments");
                    throw new BillingIntegrationException(
                            "Simulated payments are not permitted in this environment", "SIMULATION_DISALLOWED");
                }
                transactionId = "SIM-TX-" + payment.getId();
                confirmed = false;
            } else {
                try {
                    PaymentGateway.ExecutedCheckout executed = paymentGateway.executeAndVerify(
                            payment.getPaypalPaymentId(),
                            payerId,
                            payment.getAmount(),
                            payment.getCurrency() != null ? payment.getCurrency() : normalizedCurrency());
                    transactionId = executed.transactionId();
                    confirmed = true;
                } catch (BillingIntegrationException ex) {
                    coordinator.markProviderFailed(caller, payment.getId(), ex.getMessage());
                    throw ex;
                }
            }
            coordinator.recordProviderCaptured(caller, payment.getId(), transactionId, confirmed);
        }

        FinalizedPayment finalized = coordinator.finalizeLocalCompletionAndReceipt(caller, payment.getId());
        String msg = finalized.payment().getProviderMode() == Payment.ProviderMode.SIMULATED
                ? "Simulated development payment completed (not provider-confirmed)."
                : "Payment verified and confirmed with PayPal sandbox.";
        return toActionResponse(msg, finalized.payment(), finalized.receipt());
    }

    private PaymentActionResponse toActionResponse(String message, Payment payment, ReceiptResponse receipt) {
        Payment.ProviderMode mode = payment.getProviderMode() != null
                ? payment.getProviderMode()
                : Payment.ProviderMode.SIMULATED;
        return new PaymentActionResponse(
                true,
                message,
                payment.getId(),
                payment.getAppointmentId(),
                null,
                payment.getAmount(),
                payment.getCurrency() != null ? payment.getCurrency() : normalizedCurrency(),
                mode,
                mode == Payment.ProviderMode.SIMULATED,
                Boolean.TRUE.equals(payment.getProviderConfirmed()),
                payment.getStatus(),
                payment.getReconciliationStatus(),
                receipt != null ? receipt.receiptNumber() : null);
    }

    private BigDecimal normalizedFee() {
        BigDecimal fee = consultationFee != null ? consultationFee : DEFAULT_CONSULTATION_FEE;
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizedCurrency() {
        if (billingCurrency == null || billingCurrency.isBlank()) {
            return "USD";
        }
        return billingCurrency.trim().toUpperCase(Locale.ROOT);
    }

    private String generateSimulatedApprovalUrl(Long paymentId) {
        return frontendUrl + "/paypal-checkout?paymentId=" + paymentId
                + "&PayerID=SIMULATED_PAYER_" + paymentId
                + "&token=SIM-" + paymentId
                + "&simulated=true";
    }
}

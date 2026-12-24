package com.mediway.backend.billing;

import com.mediway.backend.billing.BillingDtos.CancelPaymentRequest;
import com.mediway.backend.billing.BillingDtos.CreatePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecutePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecuteTokenPaymentRequest;
import com.mediway.backend.billing.BillingDtos.PaymentActionResponse;
import com.mediway.backend.billing.BillingDtos.PaymentResponse;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.AppointmentRepository;
import com.mediway.backend.repository.PaymentRepository;
import com.mediway.backend.security.AccessPolicy;
import com.paypal.api.payments.Amount;
import com.paypal.api.payments.Links;
import com.paypal.api.payments.Payer;
import com.paypal.api.payments.PaymentExecution;
import com.paypal.api.payments.RedirectUrls;
import com.paypal.api.payments.Transaction;
import com.paypal.base.rest.APIContext;
import com.paypal.base.rest.PayPalRESTException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BillingService {
    private static final Logger logger = LoggerFactory.getLogger(BillingService.class);
    private static final BigDecimal CONSULTATION_FEE = new BigDecimal("500.00");

    private final PaymentRepository payments;
    private final AppointmentRepository appointments;
    private final AccessPolicy access;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl = "http://localhost:5173";

    @Value("${paypal.client.id:}")
    private String paypalClientId;

    @Value("${paypal.client.secret:}")
    private String paypalClientSecret;

    @Value("${paypal.mode:sandbox}")
    private String paypalMode;

    @Value("${paypal.use-simulated-checkout:true}")
    private boolean useSimulatedCheckout;

    public BillingService(
            PaymentRepository payments,
            AppointmentRepository appointments,
            AccessPolicy access) {
        this.payments = payments;
        this.appointments = appointments;
        this.access = access;
    }

    @Transactional
    public PaymentActionResponse createPayment(AccountPrincipal caller, CreatePaymentRequest request) {
        Appointment appointment = access.appointment(caller, request.appointmentId());
        access.require(appointment.getPatientId().equals(caller.profileId()));

        if (payments.existsByUserIdAndAppointmentIdAndStatus(
                caller.profileId(), request.appointmentId(), Payment.Status.COMPLETED)) {
            throw new IllegalArgumentException("Payment already completed for this appointment");
        }

        Payment payment = new Payment();
        payment.setAppointmentId(request.appointmentId());
        payment.setUserId(caller.profileId());
        payment.setAmount(CONSULTATION_FEE);
        payment.setStatus(Payment.Status.PENDING);
        payment.setPaymentMethod("PAYPAL");
        payment.setPaymentDate(LocalDateTime.now());
        Payment saved = payments.save(payment);

        String approvalUrl = initializeProviderCheckout(saved, request.appointmentId());
        return new PaymentActionResponse(
                true, "Payment created successfully", saved.getId(), saved.getAppointmentId(), approvalUrl);
    }

    @Transactional
    public PaymentActionResponse executePayment(AccountPrincipal caller, ExecutePaymentRequest request) {
        Payment payment = findByInternalOrProviderId(request.paymentId());
        verifyPaymentOwnership(caller, payment);

        if (payment.getStatus() == Payment.Status.COMPLETED) {
            throw new IllegalArgumentException("Payment already completed");
        }

        String transactionId = executeProviderPayment(payment.getPaypalPaymentId(), request.payerId());
        payment.setTransactionId(transactionId);
        payment.setStatus(Payment.Status.COMPLETED);
        payments.save(payment);

        markAppointmentCompleted(payment.getAppointmentId());
        return new PaymentActionResponse(
                true, "Payment successful! Appointment confirmed.",
                payment.getId(), payment.getAppointmentId(), null);
    }

    @Transactional
    public PaymentActionResponse executePaymentByToken(AccountPrincipal caller, ExecuteTokenPaymentRequest request) {
        String extractedId = request.token().startsWith("EC-")
                ? request.token().substring(3)
                : request.token();
        Payment payment = payments.findByPaypalPaymentId(extractedId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        verifyPaymentOwnership(caller, payment);

        if (payment.getStatus() == Payment.Status.COMPLETED) {
            throw new IllegalArgumentException("Payment already completed");
        }

        String transactionId = executeProviderPayment(extractedId, request.payerId());
        payment.setTransactionId(transactionId);
        payment.setStatus(Payment.Status.COMPLETED);
        payments.save(payment);

        markAppointmentCompleted(payment.getAppointmentId());
        return new PaymentActionResponse(
                true, "Payment successful! Appointment confirmed.",
                payment.getId(), payment.getAppointmentId(), null);
    }

    @Transactional
    public PaymentActionResponse cancelPayment(AccountPrincipal caller, CancelPaymentRequest request) {
        Payment payment = payments.findById(request.paymentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        verifyPaymentOwnership(caller, payment);

        payment.setStatus(Payment.Status.FAILED);
        payments.save(payment);
        return new PaymentActionResponse(true, "Payment cancelled", payment.getId(), payment.getAppointmentId(), null);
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

    private Payment findByInternalOrProviderId(String rawId) {
        try {
            Long id = Long.valueOf(rawId);
            return payments.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        } catch (NumberFormatException ignored) {
            return payments.findByPaypalPaymentId(rawId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        }
    }

    private void verifyPaymentOwnership(AccountPrincipal caller, Payment payment) {
        access.require(payment.getUserId().equals(caller.profileId()));
        access.appointment(caller, payment.getAppointmentId());
    }

    private void markAppointmentCompleted(Long appointmentId) {
        if (appointmentId == null) {
            return;
        }
        appointments.findById(appointmentId).ifPresent(appt -> {
            if (appt.getStatus() == Appointment.Status.SCHEDULED) {
                appt.setStatus(Appointment.Status.COMPLETED);
                appointments.save(appt);
            }
        });
    }

    private String initializeProviderCheckout(Payment savedPayment, Long appointmentId) {
        if (canUsePayPalSdk()) {
            try {
                Payer payer = new Payer();
                payer.setPaymentMethod("paypal");

                Amount amountObj = new Amount();
                amountObj.setCurrency("USD");
                amountObj.setTotal(String.format("%.2f", CONSULTATION_FEE.doubleValue()));

                Transaction transaction = new Transaction();
                transaction.setAmount(amountObj);
                transaction.setDescription("Appointment payment: " + appointmentId);

                RedirectUrls redirectUrls = new RedirectUrls();
                redirectUrls.setCancelUrl(frontendUrl + "/appointments");
                redirectUrls.setReturnUrl(frontendUrl + "/paypal-checkout");

                com.paypal.api.payments.Payment paypalPayment = new com.paypal.api.payments.Payment();
                paypalPayment.setIntent("sale");
                paypalPayment.setPayer(payer);
                paypalPayment.setTransactions(Collections.singletonList(transaction));
                paypalPayment.setRedirectUrls(redirectUrls);

                APIContext apiContext = new APIContext(paypalClientId, paypalClientSecret, paypalMode);
                com.paypal.api.payments.Payment created = paypalPayment.create(apiContext);
                savedPayment.setPaypalPaymentId(created.getId());
                payments.save(savedPayment);

                for (Links link : created.getLinks()) {
                    if ("approval_url".equalsIgnoreCase(link.getRel())) {
                        return link.getHref();
                    }
                }
            } catch (PayPalRESTException pre) {
                logger.error("PayPal REST exception while creating payment; falling back to simulated checkout", pre);
            }
        }
        savedPayment.setPaypalPaymentId("SIM-" + savedPayment.getId());
        payments.save(savedPayment);
        return generateSimulatedApprovalUrl(savedPayment.getId());
    }

    private String executeProviderPayment(String paypalPaymentId, String payerId) {
        if (canUsePayPalSdk() && paypalPaymentId != null && !paypalPaymentId.startsWith("SIM-")) {
            try {
                APIContext apiContext = new APIContext(paypalClientId, paypalClientSecret, paypalMode);
                com.paypal.api.payments.Payment paypalPayment = new com.paypal.api.payments.Payment();
                paypalPayment.setId(paypalPaymentId);
                PaymentExecution execution = new PaymentExecution();
                execution.setPayerId(payerId);
                com.paypal.api.payments.Payment executed = paypalPayment.execute(apiContext, execution);
                return executed.getTransactions().get(0).getRelatedResources().get(0).getSale().getId();
            } catch (PayPalRESTException pre) {
                logger.error("PayPal REST exception while executing payment", pre);
                return "PAYPAL-" + System.currentTimeMillis();
            }
        }
        return "SIM-TX-" + System.currentTimeMillis();
    }

    private boolean canUsePayPalSdk() {
        return !useSimulatedCheckout
                && paypalClientId != null && !paypalClientId.isBlank()
                && paypalClientSecret != null && !paypalClientSecret.isBlank()
                && ("sandbox".equals(paypalMode) || "live".equals(paypalMode));
    }

    private String generateSimulatedApprovalUrl(Long paymentId) {
        return frontendUrl + "/paypal-checkout?paymentId=" + paymentId
                + "&PayerID=SIMULATED_PAYER_" + paymentId
                + "&token=SIM-" + paymentId;
    }
}

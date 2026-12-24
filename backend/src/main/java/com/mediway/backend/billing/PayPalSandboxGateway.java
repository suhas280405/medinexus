package com.mediway.backend.billing;

import com.paypal.api.payments.Amount;
import com.paypal.api.payments.Links;
import com.paypal.api.payments.Payer;
import com.paypal.api.payments.Payment;
import com.paypal.api.payments.PaymentExecution;
import com.paypal.api.payments.RedirectUrls;
import com.paypal.api.payments.RelatedResources;
import com.paypal.api.payments.Sale;
import com.paypal.api.payments.Transaction;
import com.paypal.base.rest.APIContext;
import com.paypal.base.rest.PayPalRESTException;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PayPalSandboxGateway implements PaymentGateway {
    private static final Logger logger = LoggerFactory.getLogger(PayPalSandboxGateway.class);

    @Value("${paypal.client.id:}")
    private String paypalClientId;

    @Value("${paypal.client.secret:}")
    private String paypalClientSecret;

    @Value("${paypal.mode:sandbox}")
    private String paypalMode;

    @Override
    public CreatedCheckout createSandboxPayment(
            Long appointmentId, BigDecimal amount, String currency, String frontendUrl) {
        APIContext apiContext = configuredContext();
        try {
            Payer payer = new Payer();
            payer.setPaymentMethod("paypal");

            Amount amountObj = new Amount();
            amountObj.setCurrency(currency);
            amountObj.setTotal(String.format(Locale.US, "%.2f", amount.doubleValue()));

            Transaction transaction = new Transaction();
            transaction.setAmount(amountObj);
            transaction.setDescription("MediNexus appointment payment: " + appointmentId);

            RedirectUrls redirectUrls = new RedirectUrls();
            redirectUrls.setCancelUrl(frontendUrl + "/appointments");
            redirectUrls.setReturnUrl(frontendUrl + "/paypal-checkout");

            Payment paypalPayment = new Payment();
            paypalPayment.setIntent("sale");
            paypalPayment.setPayer(payer);
            paypalPayment.setTransactions(Collections.singletonList(transaction));
            paypalPayment.setRedirectUrls(redirectUrls);

            Payment created = paypalPayment.create(apiContext);
            String approvalUrl = created.getLinks().stream()
                    .filter(l -> "approval_url".equalsIgnoreCase(l.getRel()))
                    .map(Links::getHref)
                    .findFirst()
                    .orElseThrow(() -> new BillingIntegrationException(
                            "Payment provider did not return an approval URL", "PROVIDER_PROTOCOL_ERROR"));

            return new CreatedCheckout(created.getId(), approvalUrl);
        } catch (PayPalRESTException pre) {
            logger.error("PayPal sandbox create failed for appointment={}: {}", appointmentId, pre.getMessage());
            throw new BillingIntegrationException(
                    "Unable to initialize PayPal sandbox payment", "PROVIDER_UNAVAILABLE", pre);
        }
    }

    @Override
    public ExecutedCheckout executeAndVerify(
            String providerPaymentId, String payerId, BigDecimal expectedAmount, String expectedCurrency) {
        if (providerPaymentId == null || providerPaymentId.isBlank() || providerPaymentId.startsWith("SIM-")) {
            throw new BillingIntegrationException(
                    "Invalid sandbox provider payment identifier", "INVALID_PROVIDER_PAYMENT");
        }
        APIContext apiContext = configuredContext();
        try {
            Payment paypalPayment = new Payment();
            paypalPayment.setId(providerPaymentId);

            PaymentExecution execution = new PaymentExecution();
            execution.setPayerId(payerId);

            Payment executed = paypalPayment.execute(apiContext, execution);
            if (!"approved".equalsIgnoreCase(executed.getState())) {
                throw new BillingIntegrationException(
                        "Payment provider did not approve transaction", "PROVIDER_NOT_APPROVED");
            }
            Transaction tx = executed.getTransactions() != null && !executed.getTransactions().isEmpty()
                    ? executed.getTransactions().get(0)
                    : null;
            if (tx == null || tx.getAmount() == null) {
                throw new BillingIntegrationException(
                        "Payment provider returned incomplete transaction metadata", "PROVIDER_PROTOCOL_ERROR");
            }
            String verifiedCurrency = tx.getAmount().getCurrency();
            BigDecimal verifiedAmount = new BigDecimal(tx.getAmount().getTotal());
            if (!expectedCurrency.equalsIgnoreCase(verifiedCurrency)
                    || verifiedAmount.compareTo(expectedAmount) != 0) {
                throw new BillingIntegrationException(
                        "Provider amount or currency verification failed", "AMOUNT_MISMATCH");
            }
            Sale sale = tx.getRelatedResources() != null && !tx.getRelatedResources().isEmpty()
                    ? tx.getRelatedResources().stream()
                            .map(RelatedResources::getSale)
                            .filter(java.util.Objects::nonNull)
                            .findFirst()
                            .orElse(null)
                    : null;
            String saleId = sale != null ? sale.getId() : executed.getId();
            if (sale != null && sale.getState() != null && !"completed".equalsIgnoreCase(sale.getState())) {
                throw new BillingIntegrationException(
                        "Provider sale is not in completed state", "SALE_NOT_COMPLETED");
            }
            return new ExecutedCheckout(saleId, verifiedCurrency.toUpperCase(Locale.ROOT), verifiedAmount);
        } catch (PayPalRESTException pre) {
            logger.error("PayPal sandbox execute failed for providerPaymentId={}: {}", providerPaymentId, pre.getMessage());
            throw new BillingIntegrationException(
                    "Unable to verify payment with PayPal sandbox", "PROVIDER_UNAVAILABLE", pre);
        }
    }

    private APIContext configuredContext() {
        if (paypalClientId == null || paypalClientId.isBlank()
                || paypalClientSecret == null || paypalClientSecret.isBlank()
                || !("sandbox".equalsIgnoreCase(paypalMode) || "live".equalsIgnoreCase(paypalMode))) {
            throw new BillingIntegrationException(
                    "PayPal sandbox credentials are not configured", "PROVIDER_NOT_CONFIGURED");
        }
        return new APIContext(paypalClientId, paypalClientSecret, paypalMode);
    }
}

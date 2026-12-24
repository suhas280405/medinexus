package com.mediway.backend.billing;

import java.math.BigDecimal;

public interface PaymentGateway {
    record CreatedCheckout(String providerPaymentId, String approvalUrl) { }

    record ExecutedCheckout(String transactionId, String verifiedCurrency, BigDecimal verifiedAmount) { }

    CreatedCheckout createSandboxPayment(
            Long appointmentId, BigDecimal amount, String currency, String frontendUrl);

    ExecutedCheckout executeAndVerify(
            String providerPaymentId, String payerId, BigDecimal expectedAmount, String expectedCurrency);
}

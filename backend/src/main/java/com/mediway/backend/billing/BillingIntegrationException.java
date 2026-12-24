package com.mediway.backend.billing;

public class BillingIntegrationException extends RuntimeException {
    private final String reasonCode;

    public BillingIntegrationException(String message, String reasonCode) {
        super(message);
        this.reasonCode = reasonCode;
    }

    public BillingIntegrationException(String message, String reasonCode, Throwable cause) {
        super(message, cause);
        this.reasonCode = reasonCode;
    }

    public String getReasonCode() {
        return reasonCode;
    }
}

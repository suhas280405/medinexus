package com.mediway.backend.billing;

import com.mediway.backend.billing.BillingDtos.PaymentActionResponse;
import com.mediway.backend.billing.BillingDtos.ReconciliationSummaryResponse;
import com.mediway.backend.security.AccessPolicy;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class AdminBillingController {
    private final BillingService billing;
    private final AccessPolicy access;

    public AdminBillingController(BillingService billing, AccessPolicy access) {
        this.billing = billing;
        this.access = access;
    }

    @PostMapping({"/admin/payments/{paymentId}/reconcile", "/api/v1/admin/payments/{paymentId}/reconcile"})
    public PaymentActionResponse reconcileOne(@PathVariable Long paymentId, Authentication auth) {
        return billing.reconcilePayment(access.caller(auth), paymentId);
    }

    @PostMapping({"/admin/payments/reconcile", "/api/v1/admin/payments/reconcile"})
    public ReconciliationSummaryResponse reconcileAll(Authentication auth) {
        return billing.reconcilePendingPayments(access.caller(auth));
    }
}

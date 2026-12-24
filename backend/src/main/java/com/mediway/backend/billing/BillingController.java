package com.mediway.backend.billing;

import com.mediway.backend.billing.BillingDtos.CancelPaymentRequest;
import com.mediway.backend.billing.BillingDtos.CreatePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecutePaymentRequest;
import com.mediway.backend.billing.BillingDtos.ExecuteTokenPaymentRequest;
import com.mediway.backend.billing.BillingDtos.PaymentActionResponse;
import com.mediway.backend.billing.BillingDtos.PaymentResponse;
import com.mediway.backend.billing.BillingDtos.ReceiptGenerationResponse;
import com.mediway.backend.billing.BillingDtos.ReceiptResponse;
import com.mediway.backend.security.AccessPolicy;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('PATIENT')")
public class BillingController {
    private final BillingService billing;
    private final ReceiptService receipts;
    private final AccessPolicy access;

    public BillingController(BillingService billing, ReceiptService receipts, AccessPolicy access) {
        this.billing = billing;
        this.receipts = receipts;
        this.access = access;
    }

    @PostMapping({"/paypal/create", "/api/v1/payments"})
    public PaymentActionResponse createPayment(
            @Valid @RequestBody CreatePaymentRequest request,
            Authentication auth) {
        return billing.createPayment(access.caller(auth), request);
    }

    @PostMapping({"/paypal/execute", "/api/v1/payments/execute"})
    public PaymentActionResponse executePayment(
            @Valid @RequestBody ExecutePaymentRequest request,
            Authentication auth) {
        return billing.executePayment(access.caller(auth), request);
    }

    @PostMapping({"/paypal/execute-token", "/api/v1/payments/execute-token"})
    public PaymentActionResponse executePaymentByToken(
            @Valid @RequestBody ExecuteTokenPaymentRequest request,
            Authentication auth) {
        return billing.executePaymentByToken(access.caller(auth), request);
    }

    @PostMapping({"/payments/{paymentId}/reconcile", "/api/v1/payments/{paymentId}/reconcile"})
    public PaymentActionResponse reconcilePayment(@PathVariable Long paymentId, Authentication auth) {
        return billing.reconcilePayment(access.caller(auth), paymentId);
    }

    @PostMapping({"/paypal/cancel", "/payments/cancel", "/api/v1/payments/cancel"})
    public PaymentActionResponse cancelPayment(
            @Valid @RequestBody CancelPaymentRequest request,
            Authentication auth) {
        return billing.cancelPayment(access.caller(auth), request);
    }

    @GetMapping({"/paypal/my-payments", "/api/v1/payments/me"})
    public List<PaymentResponse> getMyPayments(Authentication auth) {
        return billing.getMyPayments(access.caller(auth));
    }

    @GetMapping("/paypal/receipts/my-receipts")
    public List<PaymentResponse> getMyCompletedPayments(Authentication auth) {
        return billing.getMyCompletedPayments(access.caller(auth));
    }

    @PostMapping({"/payments/{paymentId}/generate-receipt", "/api/v1/payments/{paymentId}/receipt"})
    public ReceiptGenerationResponse generateReceipt(@PathVariable Long paymentId, Authentication auth) {
        return receipts.generateReceipt(access.caller(auth), paymentId);
    }

    @GetMapping({"/payments/receipt/payment/{paymentId}", "/api/v1/receipts/payment/{paymentId}"})
    public ReceiptResponse getReceiptByPayment(@PathVariable Long paymentId, Authentication auth) {
        return receipts.getReceiptByPayment(access.caller(auth), paymentId);
    }

    @GetMapping({"/payments/receipt/{receiptNumber}", "/api/v1/receipts/{receiptNumber}"})
    public ReceiptResponse getReceiptByNumber(@PathVariable String receiptNumber, Authentication auth) {
        return receipts.getReceiptByNumber(access.caller(auth), receiptNumber);
    }

    @GetMapping({"/payments/receipts/my-receipts", "/api/v1/receipts/me"})
    public List<ReceiptResponse> getMyReceipts(Authentication auth) {
        return receipts.getMyReceipts(access.caller(auth));
    }

    @GetMapping({"/payments/receipt/{receiptNumber}/pdf", "/api/v1/receipts/{receiptNumber}/pdf"})
    public ResponseEntity<byte[]> downloadReceiptPdf(@PathVariable String receiptNumber, Authentication auth) {
        byte[] pdfBytes = receipts.downloadReceiptPdf(access.caller(auth), receiptNumber);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("attachment", "receipt-" + receiptNumber + ".pdf");
        headers.setContentLength(pdfBytes.length);
        return new ResponseEntity<>(pdfBytes, headers, HttpStatus.OK);
    }
}

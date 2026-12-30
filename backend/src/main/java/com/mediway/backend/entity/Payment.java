package com.mediway.backend.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Column(name = "payment_method", length = 50)
    private String paymentMethod;

    @Column(name = "transaction_id", length = 100)
    private String transactionId;

    @Column(name = "paypal_payment_id", length = 100)
    private String paypalPaymentId;

    @Column(name = "payment_date")
    private LocalDateTime paymentDate;

    @Column(nullable = false, length = 3)
    private String currency = "USD";

    @Enumerated(EnumType.STRING)
    @Column(name = "provider_mode", nullable = false)
    private ProviderMode providerMode = ProviderMode.SIMULATED;

    @Column(name = "provider_confirmed", nullable = false)
    private Boolean providerConfirmed = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "reconciliation_status", nullable = false)
    private ReconciliationStatus reconciliationStatus = ReconciliationStatus.NONE;

    @Column(name = "completed_appointment_id", unique = true)
    private Long completedAppointmentId;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // Default constructor
    public Payment() {
        this.status = Status.PENDING;
        this.paymentDate = LocalDateTime.now();
        this.updatedAt = this.paymentDate;
        this.currency = "USD";
        this.providerMode = ProviderMode.SIMULATED;
        this.providerConfirmed = false;
        this.reconciliationStatus = ReconciliationStatus.NONE;
    }

    // Constructor with parameters
    public Payment(Long userId, Long appointmentId, BigDecimal amount, String paymentMethod) {
        this();
        this.userId = userId;
        this.appointmentId = appointmentId;
        this.amount = amount;
        this.paymentMethod = paymentMethod;
    }

    // Getters and setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public Long getAppointmentId() { return appointmentId; }
    public void setAppointmentId(Long appointmentId) { this.appointmentId = appointmentId; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getTransactionId() { return transactionId; }
    public void setTransactionId(String transactionId) { this.transactionId = transactionId; }

    public String getPaypalPaymentId() { return paypalPaymentId; }
    public void setPaypalPaymentId(String paypalPaymentId) { this.paypalPaymentId = paypalPaymentId; }

    public LocalDateTime getPaymentDate() { return paymentDate; }
    public void setPaymentDate(LocalDateTime paymentDate) { this.paymentDate = paymentDate; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public ProviderMode getProviderMode() { return providerMode; }
    public void setProviderMode(ProviderMode providerMode) { this.providerMode = providerMode; }

    public Boolean getProviderConfirmed() { return providerConfirmed; }
    public void setProviderConfirmed(Boolean providerConfirmed) { this.providerConfirmed = providerConfirmed; }

    public ReconciliationStatus getReconciliationStatus() { return reconciliationStatus; }
    public void setReconciliationStatus(ReconciliationStatus reconciliationStatus) { this.reconciliationStatus = reconciliationStatus; }

    public Long getCompletedAppointmentId() { return completedAppointmentId; }
    public void setCompletedAppointmentId(Long completedAppointmentId) { this.completedAppointmentId = completedAppointmentId; }

    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    @PrePersist
    protected void onCreate() {
        if (paymentDate == null) {
            paymentDate = LocalDateTime.now();
        }
        if (updatedAt == null) {
            updatedAt = paymentDate;
        }
        if (status == null) {
            status = Status.PENDING;
        }
        if (currency == null || currency.isBlank()) {
            currency = "USD";
        }
        if (providerMode == null) {
            providerMode = ProviderMode.SIMULATED;
        }
        if (providerConfirmed == null) {
            providerConfirmed = false;
        }
        if (reconciliationStatus == null) {
            reconciliationStatus = ReconciliationStatus.NONE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public enum Status {
        PENDING,
        COMPLETED,
        FAILED
    }

    public enum ProviderMode {
        SIMULATED,
        PAYPAL_SANDBOX
    }

    public enum ReconciliationStatus {
        NONE,
        PROVIDER_CAPTURED_LOCAL_PENDING,
        RECONCILED,
        PROVIDER_FAILED,
        EXECUTING
    }
}

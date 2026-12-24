package com.mediway.backend.clinical;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "medical_record_revisions")
public class MedicalRecordRevision {
    public enum Action {
        CREATED,
        CORRECTED,
        VOIDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "medical_record_id", nullable = false)
    private Long medicalRecordId;

    @Column(name = "revision_number", nullable = false)
    private Integer revisionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Action action;

    @Column(columnDefinition = "TEXT")
    private String diagnosis;

    @Column(columnDefinition = "TEXT")
    private String treatment;

    @Column(columnDefinition = "TEXT")
    private String prescription;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "author_account_id", nullable = false)
    private Long authorAccountId;

    @Column(name = "author_doctor_id")
    private Long authorDoctorId;

    @Column(name = "correction_reason", length = 500)
    private String correctionReason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public MedicalRecordRevision() { }

    public MedicalRecordRevision(
            Long medicalRecordId,
            Integer revisionNumber,
            Action action,
            String diagnosis,
            String treatment,
            String prescription,
            String notes,
            Long authorAccountId,
            Long authorDoctorId,
            String correctionReason,
            LocalDateTime createdAt) {
        this.medicalRecordId = medicalRecordId;
        this.revisionNumber = revisionNumber;
        this.action = action;
        this.diagnosis = diagnosis;
        this.treatment = treatment;
        this.prescription = prescription;
        this.notes = notes;
        this.authorAccountId = authorAccountId;
        this.authorDoctorId = authorDoctorId;
        this.correctionReason = correctionReason;
        this.createdAt = createdAt;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public Long getMedicalRecordId() { return medicalRecordId; }
    public Integer getRevisionNumber() { return revisionNumber; }
    public Action getAction() { return action; }
    public String getDiagnosis() { return diagnosis; }
    public String getTreatment() { return treatment; }
    public String getPrescription() { return prescription; }
    public String getNotes() { return notes; }
    public Long getAuthorAccountId() { return authorAccountId; }
    public Long getAuthorDoctorId() { return authorDoctorId; }
    public String getCorrectionReason() { return correctionReason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}

package com.mediway.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "medical_records")
public class MedicalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @Column(name = "appointment_id")
    private Long appointmentId;

    @Column(columnDefinition = "TEXT")
    private String diagnosis;

    @Column(columnDefinition = "TEXT")
    private String treatment;

    @Column(columnDefinition = "TEXT")
    private String prescription;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "record_date")
    private LocalDateTime recordDate;

    @Column(name = "current_revision", nullable = false)
    private Integer currentRevision = 1;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "last_corrected_by_doctor_id")
    private Long lastCorrectedByDoctorId;

    @Column(name = "correction_reason", length = 500)
    private String correctionReason;

    @Column(nullable = false)
    private Boolean voided = false;

    // Default constructor
    public MedicalRecord() {
        this.recordDate = LocalDateTime.now();
        this.updatedAt = this.recordDate;
        this.currentRevision = 1;
        this.voided = false;
    }

    // Constructor with parameters
    public MedicalRecord(Long patientId, Long doctorId, Long appointmentId, String diagnosis, String treatment, String prescription, String notes) {
        this();
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.appointmentId = appointmentId;
        this.diagnosis = diagnosis;
        this.treatment = treatment;
        this.prescription = prescription;
        this.notes = notes;
    }

    // Getters and setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }

    public Long getDoctorId() { return doctorId; }
    public void setDoctorId(Long doctorId) { this.doctorId = doctorId; }

    public Long getAppointmentId() { return appointmentId; }
    public void setAppointmentId(Long appointmentId) { this.appointmentId = appointmentId; }

    public String getDiagnosis() { return diagnosis; }
    public void setDiagnosis(String diagnosis) { this.diagnosis = diagnosis; }

    public String getTreatment() { return treatment; }
    public void setTreatment(String treatment) { this.treatment = treatment; }

    public String getPrescription() { return prescription; }
    public void setPrescription(String prescription) { this.prescription = prescription; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public LocalDateTime getRecordDate() { return recordDate; }
    public void setRecordDate(LocalDateTime recordDate) { this.recordDate = recordDate; }

    public Integer getCurrentRevision() { return currentRevision; }
    public void setCurrentRevision(Integer currentRevision) { this.currentRevision = currentRevision; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public Long getLastCorrectedByDoctorId() { return lastCorrectedByDoctorId; }
    public void setLastCorrectedByDoctorId(Long lastCorrectedByDoctorId) { this.lastCorrectedByDoctorId = lastCorrectedByDoctorId; }

    public String getCorrectionReason() { return correctionReason; }
    public void setCorrectionReason(String correctionReason) { this.correctionReason = correctionReason; }

    public Boolean getVoided() { return voided; }
    public void setVoided(Boolean voided) { this.voided = voided; }

    @PrePersist
    protected void onCreate() {
        if (recordDate == null) {
            recordDate = LocalDateTime.now();
        }
        if (updatedAt == null) {
            updatedAt = recordDate;
        }
        if (currentRevision == null) {
            currentRevision = 1;
        }
        if (voided == null) {
            voided = false;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}

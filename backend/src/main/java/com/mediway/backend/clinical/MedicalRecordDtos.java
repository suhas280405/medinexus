package com.mediway.backend.clinical;

import com.mediway.backend.entity.MedicalRecord;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public final class MedicalRecordDtos {
    private MedicalRecordDtos() { }

    public record ClinicalRecordRequest(
            Long patientId,
            Long appointmentId,
            @Size(max = 5000) String diagnosis,
            @Size(max = 5000) String treatment,
            @Size(max = 5000) String prescription,
            @Size(max = 5000) String notes,
            @Size(max = 500) String correctionReason) {
        public ClinicalRecordRequest(
                Long patientId,
                Long appointmentId,
                String diagnosis,
                String treatment,
                String prescription,
                String notes) {
            this(patientId, appointmentId, diagnosis, treatment, prescription, notes, null);
        }
    }

    public record MedicalRecordResponse(
            Long id,
            Long patientId,
            Long doctorId,
            Long appointmentId,
            String diagnosis,
            String treatment,
            String prescription,
            String notes,
            LocalDateTime recordDate,
            Integer currentRevision,
            LocalDateTime updatedAt,
            Long lastCorrectedByDoctorId,
            String correctionReason,
            boolean voided) {
        public static MedicalRecordResponse from(MedicalRecord record) {
            return new MedicalRecordResponse(
                    record.getId(),
                    record.getPatientId(),
                    record.getDoctorId(),
                    record.getAppointmentId(),
                    record.getDiagnosis(),
                    record.getTreatment(),
                    record.getPrescription(),
                    record.getNotes(),
                    record.getRecordDate(),
                    record.getCurrentRevision() != null ? record.getCurrentRevision() : 1,
                    record.getUpdatedAt(),
                    record.getLastCorrectedByDoctorId(),
                    record.getCorrectionReason(),
                    Boolean.TRUE.equals(record.getVoided()));
        }
    }

    public record MedicalRecordRevisionResponse(
            Long id,
            Long medicalRecordId,
            Integer revisionNumber,
            MedicalRecordRevision.Action action,
            String diagnosis,
            String treatment,
            String prescription,
            String notes,
            Long authorDoctorId,
            String correctionReason,
            LocalDateTime createdAt) {
        public static MedicalRecordRevisionResponse from(MedicalRecordRevision revision) {
            return new MedicalRecordRevisionResponse(
                    revision.getId(),
                    revision.getMedicalRecordId(),
                    revision.getRevisionNumber(),
                    revision.getAction(),
                    revision.getDiagnosis(),
                    revision.getTreatment(),
                    revision.getPrescription(),
                    revision.getNotes(),
                    revision.getAuthorDoctorId(),
                    revision.getCorrectionReason(),
                    revision.getCreatedAt());
        }
    }

    public record MedicalRecordMutationResponse(boolean success, MedicalRecordResponse record) { }
}

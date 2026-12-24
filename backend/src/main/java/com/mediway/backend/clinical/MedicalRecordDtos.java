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
            @Size(max = 5000) String notes) { }

    public record MedicalRecordResponse(
            Long id,
            Long patientId,
            Long doctorId,
            Long appointmentId,
            String diagnosis,
            String treatment,
            String prescription,
            String notes,
            LocalDateTime recordDate) {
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
                    record.getRecordDate());
        }
    }

    public record MedicalRecordMutationResponse(boolean success, MedicalRecordResponse record) { }
}

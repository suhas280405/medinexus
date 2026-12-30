package com.mediway.backend.clinical;

import com.mediway.backend.audit.AuditService;
import com.mediway.backend.clinical.MedicalRecordDtos.ClinicalRecordRequest;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordMutationResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordRevisionResponse;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.MedicalRecord;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.scheduling.SchedulingConflictException;
import com.mediway.backend.security.AccessPolicy;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MedicalRecordService {
    private final MedicalRecordRepository records;
    private final MedicalRecordRevisionRepository revisions;
    private final AuditService audit;
    private final AccessPolicy access;

    public MedicalRecordService(
            MedicalRecordRepository records,
            MedicalRecordRevisionRepository revisions,
            AuditService audit,
            AccessPolicy access) {
        this.records = records;
        this.revisions = revisions;
        this.audit = audit;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForCaller(AccountPrincipal caller) {
        List<MedicalRecord> list = access.admin(caller)
                ? records.findByVoidedFalseOrderByRecordDateDesc(Pageable.unpaged()).getContent()
                : caller.role() == Account.Role.PATIENT
                        ? records.findByPatientIdAndVoidedFalseOrderByRecordDateDesc(caller.profileId())
                        : records.findByDoctorIdAndVoidedFalseOrderByRecordDateDesc(caller.profileId());
        return list.stream().map(MedicalRecordResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Page<MedicalRecordResponse> listPagedForCaller(AccountPrincipal caller, Pageable pageable) {
        Page<MedicalRecord> page = access.admin(caller)
                ? records.findByVoidedFalseOrderByRecordDateDesc(pageable)
                : caller.role() == Account.Role.PATIENT
                        ? records.findByPatientIdAndVoidedFalseOrderByRecordDateDesc(caller.profileId(), pageable)
                        : records.findByDoctorIdAndVoidedFalseOrderByRecordDateDesc(caller.profileId(), pageable);
        return page.map(MedicalRecordResponse::from);
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForPatient(AccountPrincipal caller, Long patientId) {
        access.patient(caller, patientId);
        return records.findByPatientIdAndVoidedFalseOrderByRecordDateDesc(patientId).stream()
                .map(MedicalRecordResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForDoctor(AccountPrincipal caller, Long doctorId) {
        access.require(access.admin(caller)
                || (caller.role() == Account.Role.DOCTOR && doctorId.equals(caller.profileId())));
        return records.findByDoctorIdAndVoidedFalseOrderByRecordDateDesc(doctorId).stream()
                .map(MedicalRecordResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForAppointment(AccountPrincipal caller, Long appointmentId) {
        access.appointment(caller, appointmentId);
        return records.findByAppointmentIdAndVoidedFalseOrderByRecordDateDesc(appointmentId).stream()
                .map(MedicalRecordResponse::from)
                .toList();
    }

    @Transactional
    public MedicalRecordResponse getOne(AccountPrincipal caller, Long recordId) {
        MedicalRecord record = find(recordId);
        access.patient(caller, record.getPatientId());
        audit.record(caller, "MEDICAL_RECORD_VIEWED", "MEDICAL_RECORD", record.getId(), "SUCCESS",
                safeRecordMetadata(record));
        return MedicalRecordResponse.from(record);
    }

    @Transactional
    public List<MedicalRecordRevisionResponse> getHistory(AccountPrincipal caller, Long recordId) {
        MedicalRecord record = find(recordId);
        access.patient(caller, record.getPatientId());
        audit.record(caller, "MEDICAL_RECORD_HISTORY_VIEWED", "MEDICAL_RECORD", record.getId(), "SUCCESS",
                safeRecordMetadata(record));
        return revisions.findByMedicalRecordIdOrderByRevisionNumberAsc(recordId).stream()
                .map(MedicalRecordRevisionResponse::from)
                .toList();
    }

    @Transactional
    public MedicalRecordMutationResponse create(AccountPrincipal caller, ClinicalRecordRequest input) {
        Long resolvedPatientId = input.patientId();
        Appointment linkedAppointment = null;
        if (input.appointmentId() != null) {
            // Serialize saves even when the appointment has no record yet.
            linkedAppointment = access.appointmentForUpdate(caller, input.appointmentId());
            if (linkedAppointment.getStatus() == Appointment.Status.CANCELLED) {
                throw new SchedulingConflictException(
                        "Cannot record clinical consultation against a cancelled appointment",
                        "CANCELLED_APPOINTMENT");
            }
            if (resolvedPatientId == null) {
                resolvedPatientId = linkedAppointment.getPatientId();
            }
            access.require(linkedAppointment.getPatientId().equals(resolvedPatientId)
                    && linkedAppointment.getDoctorId().equals(caller.profileId()));
        }
        access.require(resolvedPatientId != null && access.treats(caller, resolvedPatientId));

        if (linkedAppointment != null) {
            List<MedicalRecord> active = records.findByAppointmentIdAndVoidedFalseOrderByIdAsc(input.appointmentId());
            if (!active.isEmpty()) {
                MedicalRecord existing = active.get(0);
                access.require(existing.getDoctorId().equals(caller.profileId())
                        && existing.getPatientId().equals(resolvedPatientId));
                if (active.size() == 1 && Objects.equals(existing.getDiagnosis(), input.diagnosis())
                        && Objects.equals(existing.getTreatment(), input.treatment())
                        && Objects.equals(existing.getPrescription(), input.prescription())
                        && Objects.equals(existing.getNotes(), input.notes())) {
                    return new MedicalRecordMutationResponse(true, MedicalRecordResponse.from(existing));
                }
                throw new SchedulingConflictException(
                        "This appointment already has a record. Open it to make corrections.",
                        "RECORD_ALREADY_EXISTS");
            }
        }

        LocalDateTime now = LocalDateTime.now();
        MedicalRecord record = new MedicalRecord(
                resolvedPatientId,
                caller.profileId(),
                input.appointmentId(),
                input.diagnosis(),
                input.treatment(),
                input.prescription(),
                input.notes());
        record.setRecordDate(now);
        record.setUpdatedAt(now);
        record.setCurrentRevision(1);
        record.setVoided(false);

        MedicalRecord saved = records.save(record);
        revisions.save(new MedicalRecordRevision(
                saved.getId(),
                1,
                MedicalRecordRevision.Action.CREATED,
                saved.getDiagnosis(),
                saved.getTreatment(),
                saved.getPrescription(),
                saved.getNotes(),
                caller.accountId(),
                caller.profileId(),
                null,
                now));
        audit.record(caller, "MEDICAL_RECORD_CREATED", "MEDICAL_RECORD", saved.getId(), "SUCCESS",
                safeRecordMetadata(saved));
        return new MedicalRecordMutationResponse(true, MedicalRecordResponse.from(saved));
    }

    @Transactional
    public MedicalRecordMutationResponse update(AccountPrincipal caller, Long recordId, ClinicalRecordRequest input) {
        MedicalRecord record = find(recordId);
        access.require(record.getDoctorId().equals(caller.profileId())
                && access.treats(caller, record.getPatientId()));
        if (Boolean.TRUE.equals(record.getVoided())) {
            throw new SchedulingConflictException(
                    "Voided medical records cannot be corrected",
                    "RECORD_VOIDED");
        }

        LocalDateTime now = LocalDateTime.now();
        int nextRevision = (record.getCurrentRevision() != null ? record.getCurrentRevision() : 1) + 1;
        String reason = normalizeReason(input.correctionReason());

        record.setDiagnosis(input.diagnosis());
        record.setTreatment(input.treatment());
        record.setPrescription(input.prescription());
        record.setNotes(input.notes());
        record.setCurrentRevision(nextRevision);
        record.setUpdatedAt(now);
        record.setLastCorrectedByDoctorId(caller.profileId());
        record.setCorrectionReason(reason);

        MedicalRecord saved = records.save(record);
        revisions.save(new MedicalRecordRevision(
                saved.getId(),
                nextRevision,
                MedicalRecordRevision.Action.CORRECTED,
                saved.getDiagnosis(),
                saved.getTreatment(),
                saved.getPrescription(),
                saved.getNotes(),
                caller.accountId(),
                caller.profileId(),
                reason,
                now));
        audit.record(caller, "MEDICAL_RECORD_CORRECTED", "MEDICAL_RECORD", saved.getId(), "SUCCESS",
                safeRecordMetadata(saved));
        return new MedicalRecordMutationResponse(true, MedicalRecordResponse.from(saved));
    }

    @Transactional
    public void delete(AccountPrincipal caller, Long recordId) {
        MedicalRecord record = find(recordId);
        access.require(record.getDoctorId().equals(caller.profileId())
                && access.treats(caller, record.getPatientId()));
        if (Boolean.TRUE.equals(record.getVoided())) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        int nextRevision = (record.getCurrentRevision() != null ? record.getCurrentRevision() : 1) + 1;
        record.setVoided(true);
        record.setCurrentRevision(nextRevision);
        record.setUpdatedAt(now);
        record.setLastCorrectedByDoctorId(caller.profileId());
        record.setCorrectionReason("Voided by authoring clinician");

        MedicalRecord saved = records.save(record);
        revisions.save(new MedicalRecordRevision(
                saved.getId(),
                nextRevision,
                MedicalRecordRevision.Action.VOIDED,
                saved.getDiagnosis(),
                saved.getTreatment(),
                saved.getPrescription(),
                saved.getNotes(),
                caller.accountId(),
                caller.profileId(),
                "Voided by authoring clinician",
                now));
        audit.record(caller, "MEDICAL_RECORD_VOIDED", "MEDICAL_RECORD", saved.getId(), "SUCCESS",
                safeRecordMetadata(saved));
    }

    private MedicalRecord find(Long id) {
        return records.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }

    /** Operational audit metadata strictly excludes clinical text or patient identifiers. */
    private static String safeRecordMetadata(MedicalRecord record) {
        return "appointmentId=" + record.getAppointmentId()
                + ",revision=" + (record.getCurrentRevision() != null ? record.getCurrentRevision() : 1)
                + ",voided=" + Boolean.TRUE.equals(record.getVoided())
                + ",hasPrescription=" + (record.getPrescription() != null && !record.getPrescription().isBlank());
    }
}

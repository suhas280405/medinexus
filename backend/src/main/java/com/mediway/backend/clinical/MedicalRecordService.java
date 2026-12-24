package com.mediway.backend.clinical;

import com.mediway.backend.clinical.MedicalRecordDtos.ClinicalRecordRequest;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordMutationResponse;
import com.mediway.backend.clinical.MedicalRecordDtos.MedicalRecordResponse;
import com.mediway.backend.entity.Appointment;
import com.mediway.backend.entity.MedicalRecord;
import com.mediway.backend.identity.Account;
import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.repository.MedicalRecordRepository;
import com.mediway.backend.security.AccessPolicy;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MedicalRecordService {
    private final MedicalRecordRepository records;
    private final AccessPolicy access;

    public MedicalRecordService(MedicalRecordRepository records, AccessPolicy access) {
        this.records = records;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForCaller(AccountPrincipal caller) {
        List<MedicalRecord> list = access.admin(caller)
                ? records.findAll()
                : caller.role() == Account.Role.PATIENT
                        ? records.findByPatientIdOrderByRecordDateDesc(caller.profileId())
                        : records.findByDoctorIdOrderByRecordDateDesc(caller.profileId());
        return list.stream().map(MedicalRecordResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Page<MedicalRecordResponse> listPagedForCaller(AccountPrincipal caller, Pageable pageable) {
        Page<MedicalRecord> page = access.admin(caller)
                ? records.findAllByOrderByRecordDateDesc(pageable)
                : caller.role() == Account.Role.PATIENT
                        ? records.findByPatientIdOrderByRecordDateDesc(caller.profileId(), pageable)
                        : records.findByDoctorIdOrderByRecordDateDesc(caller.profileId(), pageable);
        return page.map(MedicalRecordResponse::from);
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForPatient(AccountPrincipal caller, Long patientId) {
        access.patient(caller, patientId);
        return records.findByPatientIdOrderByRecordDateDesc(patientId).stream()
                .map(MedicalRecordResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> listForDoctor(AccountPrincipal caller, Long doctorId) {
        access.require(access.admin(caller)
                || (caller.role() == Account.Role.DOCTOR && doctorId.equals(caller.profileId())));
        return records.findByDoctorIdOrderByRecordDateDesc(doctorId).stream()
                .map(MedicalRecordResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public MedicalRecordResponse getOne(AccountPrincipal caller, Long recordId) {
        MedicalRecord record = find(recordId);
        access.patient(caller, record.getPatientId());
        return MedicalRecordResponse.from(record);
    }

    @Transactional
    public MedicalRecordMutationResponse create(AccountPrincipal caller, ClinicalRecordRequest input) {
        access.require(input.patientId() != null && access.treats(caller, input.patientId()));
        if (input.appointmentId() != null) {
            Appointment appointment = access.appointment(caller, input.appointmentId());
            access.require(appointment.getPatientId().equals(input.patientId())
                    && appointment.getStatus() != Appointment.Status.CANCELLED);
        }
        MedicalRecord record = new MedicalRecord(
                input.patientId(),
                caller.profileId(),
                input.appointmentId(),
                input.diagnosis(),
                input.treatment(),
                input.prescription(),
                input.notes());
        return new MedicalRecordMutationResponse(true, MedicalRecordResponse.from(records.save(record)));
    }

    @Transactional
    public MedicalRecordMutationResponse update(AccountPrincipal caller, Long recordId, ClinicalRecordRequest input) {
        MedicalRecord record = find(recordId);
        access.require(record.getDoctorId().equals(caller.profileId())
                && access.treats(caller, record.getPatientId()));
        record.setDiagnosis(input.diagnosis());
        record.setTreatment(input.treatment());
        record.setPrescription(input.prescription());
        record.setNotes(input.notes());
        return new MedicalRecordMutationResponse(true, MedicalRecordResponse.from(records.save(record)));
    }

    @Transactional
    public void delete(AccountPrincipal caller, Long recordId) {
        MedicalRecord record = find(recordId);
        access.require(record.getDoctorId().equals(caller.profileId())
                && access.treats(caller, record.getPatientId()));
        records.delete(record);
    }

    private MedicalRecord find(Long id) {
        return records.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}

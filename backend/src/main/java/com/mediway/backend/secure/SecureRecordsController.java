package com.mediway.backend.secure;

import com.mediway.backend.account.*;
import com.mediway.backend.entity.*;
import com.mediway.backend.repository.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping({"/medical-records","/api/medical-records"})
public class SecureRecordsController {
    private final MedicalRecordRepository records;
    private final AppointmentRepository appointments;
    private final AccessPolicy access;
    public SecureRecordsController(MedicalRecordRepository records,AppointmentRepository appointments, AccessPolicy access) { this.records=records;this.appointments=appointments;this.access=access; }
    @GetMapping({"","/all"}) public List<MedicalRecord> list(Authentication auth) {
        var p=access.caller(auth);
        return access.admin(p)?records.findAll():p.role()==Account.Role.PATIENT?records.findByPatientIdOrderByRecordDateDesc(p.profileId()):records.findByDoctorIdOrderByRecordDateDesc(p.profileId());
    }
    @GetMapping("/patient/{id}") public List<MedicalRecord> patient(@PathVariable Long id,Authentication auth) {
        access.patient(access.caller(auth),id);return records.findByPatientIdOrderByRecordDateDesc(id);
    }
    @GetMapping("/doctor/{id}") public List<MedicalRecord> doctor(@PathVariable Long id,Authentication auth) {
        var p=access.caller(auth);access.require(access.admin(p) || (p.role()==Account.Role.DOCTOR && id.equals(p.profileId())));
        return records.findByDoctorIdOrderByRecordDateDesc(id);
    }
    @GetMapping("/{id}") public MedicalRecord one(@PathVariable Long id,Authentication auth) {
        MedicalRecord r=find(id);access.patient(access.caller(auth),r.getPatientId());return r;
    }
    public record ClinicalInput(Long patientId,Long appointmentId,String diagnosis,String treatment,String prescription,String notes) {}
    @PostMapping @PreAuthorize("hasRole('DOCTOR')") @Transactional
    public Map<String,Object> create(@RequestBody ClinicalInput input,Authentication auth) {
        var p=access.caller(auth);access.require(input.patientId()!=null && access.treats(p,input.patientId()));
        if (input.appointmentId()!=null) {
            var appointment=access.appointment(p,input.appointmentId());
            access.require(appointment.getPatientId().equals(input.patientId()) && appointment.getStatus()!=Appointment.Status.CANCELLED);
        }
        MedicalRecord record=new MedicalRecord(input.patientId(),p.profileId(),input.appointmentId(),input.diagnosis(),input.treatment(),input.prescription(),input.notes());
        return Map.of("success",true,"record",records.save(record));
    }
    @PutMapping("/{id}") @PreAuthorize("hasRole('DOCTOR')") @Transactional
    public Map<String,Object> update(@PathVariable Long id,@RequestBody ClinicalInput input,Authentication auth) {
        var p=access.caller(auth); MedicalRecord record=find(id); access.require(record.getDoctorId().equals(p.profileId()) && access.treats(p,record.getPatientId()));
        record.setDiagnosis(input.diagnosis());record.setTreatment(input.treatment());record.setPrescription(input.prescription());record.setNotes(input.notes());
        return Map.of("success",true,"record",records.save(record));
    }
    @DeleteMapping("/{id}") @PreAuthorize("hasRole('DOCTOR')") @Transactional
    public Map<String,Boolean> delete(@PathVariable Long id,Authentication auth) {
        var p=access.caller(auth);var record=find(id);access.require(record.getDoctorId().equals(p.profileId()) && access.treats(p,record.getPatientId()));
        records.delete(record);return Map.of("success",true);
    }
    private MedicalRecord find(Long id) {return records.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));}
}

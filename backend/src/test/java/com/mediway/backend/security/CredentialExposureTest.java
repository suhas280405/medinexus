package com.mediway.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediway.backend.entity.Admin;
import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.User;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CredentialExposureTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void accountResponsesNeverContainPasswords() throws Exception {
        User patient = new User(); patient.setPassword("secret");
        Doctor doctor = new Doctor(); doctor.setPassword("secret");
        Admin admin = new Admin(); admin.setPassword("secret");
        for (Object account : new Object[]{patient, doctor, admin}) {
            assertFalse(mapper.writeValueAsString(account).contains("password"));
            assertFalse(mapper.writeValueAsString(account).contains("secret"));
        }
    }
}

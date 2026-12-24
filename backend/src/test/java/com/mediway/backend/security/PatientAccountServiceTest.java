package com.mediway.backend.security;

import com.mediway.backend.entity.User;
import com.mediway.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PatientAccountServiceTest {
    @Test
    void newPatientUsesHashedPasswordAndPatientRole() {
        UserRepository users = mock(UserRepository.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        PatientAccountService accounts = new PatientAccountService(users, encoder);
        accounts.register(" Patient ", " PATIENT@example.org ", "long-password", "123");
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertEquals("patient@example.org", saved.getValue().getEmail());
        assertEquals(User.Role.PATIENT, saved.getValue().getRole());
        assertNotEquals("long-password", saved.getValue().getPassword());
        assertTrue(encoder.matches("long-password", saved.getValue().getPassword()));
    }
    @Test
    void rejectsShortPasswordsBeforeSaving() {
        UserRepository users = mock(UserRepository.class);
        PatientAccountService accounts = new PatientAccountService(users, new BCryptPasswordEncoder());
        assertThrows(IllegalArgumentException.class, () -> accounts.register("Pat", "p@example.org", "short", null));
        verifyNoInteractions(users);
    }
}

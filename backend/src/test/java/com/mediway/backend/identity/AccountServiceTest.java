package com.mediway.backend.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediway.backend.entity.User;
import com.mediway.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountServiceTest {
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final AccountService service = new AccountService(accounts, encoder);

    @Test
    void registrationCreatesOnlyHashedPatientAccounts() throws Exception {
        var patients = mock(UserRepository.class);
        ReflectionTestUtils.setField(service, "patients", patients);
        when(patients.saveAndFlush(any())).thenAnswer(call -> {
            User user = call.getArgument(0);
            user.setId(1L);
            return user;
        });
        when(accounts.saveAndFlush(any(Account.class))).thenAnswer(call -> call.getArgument(0));

        Account account = service.registerPatient(" Patient ", " PATIENT@example.org ", "long-password");
        assertEquals("patient@example.org", account.getEmail());
        assertEquals(Account.Role.PATIENT, account.getRole());
        assertTrue(encoder.matches("long-password", account.getPasswordHash()));
        String json = new ObjectMapper().writeValueAsString(account);
        assertFalse(json.contains("password"));
        assertFalse(json.contains(account.getPasswordHash()));
    }

    @Test
    void duplicateEmailsCannotCreateAnotherAccount() {
        when(accounts.existsByEmail("patient@example.org")).thenReturn(true);
        assertThrows(DataIntegrityViolationException.class,
                () -> service.registerPatient("Patient", "PATIENT@example.org", "long-password"));
        verify(accounts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInvalidEmailAndOverlongUtf8Password() {
        assertThrows(IllegalArgumentException.class, () -> service.registerPatient("Patient", "invalid", "long-password"));
        assertThrows(IllegalArgumentException.class, () -> service.registerPatient("Patient", "p@example.org", "é".repeat(40)));
        verifyNoInteractions(accounts);
    }

    @Test
    void principalHasAnExplicitRoleAndDoesNotExposeCredentials() throws Exception {
        AccountPrincipal principal = new AccountPrincipal(9L, "p@example.org", "hash-value", Account.Role.DOCTOR);
        assertEquals("ROLE_DOCTOR", principal.getAuthorities().iterator().next().getAuthority());
        assertFalse(new ObjectMapper().writeValueAsString(principal).contains("hash-value"));
    }
}

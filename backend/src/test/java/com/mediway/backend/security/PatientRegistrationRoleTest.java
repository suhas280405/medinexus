package com.mediway.backend.security;

import com.mediway.backend.dto.request.RegisterRequest;
import com.mediway.backend.entity.User;
import com.mediway.backend.repository.UserRepository;
import com.mediway.backend.service.PatientService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class PatientRegistrationRoleTest {
    @Test
    void publicRegistrationCannotChooseAdminRole() {
        UserRepository repository = mock(UserRepository.class);
        PatientService service = new PatientService();
        ReflectionTestUtils.setField(service, "userRepository", repository);
        RegisterRequest request = RegisterRequest.builder().fullName("Patient").email("patient@example.org")
            .phone("1234567890").password("example").role(User.Role.ADMIN).build();
        service.register(request);
        ArgumentCaptor<User> user = ArgumentCaptor.forClass(User.class);
        verify(repository).save(user.capture());
        assertEquals(User.Role.PATIENT, user.getValue().getRole());
    }
}

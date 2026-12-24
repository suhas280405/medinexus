package com.mediway.backend.security;

import com.mediway.backend.entity.User;
import com.mediway.backend.repository.UserRepository;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account creation for the new security flow. It is not exposed by a controller yet. */
// Superseded by account.AccountService; not registered in the application.
public class PatientAccountService {
    private final UserRepository users;
    private final PasswordEncoder passwords;

    public PatientAccountService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @Transactional
    public User register(String name, String email, String password, String phone) {
        if (name == null || name.isBlank() || email == null || email.isBlank()
                || password == null || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Invalid registration details");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmail(normalizedEmail)) {
            throw new DataIntegrityViolationException("Account already exists");
        }
        User user = new User();
        user.setName(name.trim());
        user.setEmail(normalizedEmail);
        user.setPassword(passwords.encode(password));
        user.setPhone(phone);
        user.setRole(User.Role.PATIENT);
        return users.save(user);
    }
}

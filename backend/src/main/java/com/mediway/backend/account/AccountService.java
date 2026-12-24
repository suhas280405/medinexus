package com.mediway.backend.account;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    @org.springframework.beans.factory.annotation.Autowired private com.mediway.backend.repository.UserRepository patients;
    @org.springframework.beans.factory.annotation.Autowired private com.mediway.backend.repository.DoctorRepository doctors;
    public AccountService(AccountRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts; this.passwords = passwords;
    }
    @Transactional
    public Account registerPatient(String name, String email, String password) { return registerPatient(name,email,password,null); }
    @Transactional
    public Account registerPatient(String name, String email, String password, String phone) {
        if (name == null || name.isBlank() || name.trim().length() > 100 || password == null
                || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Name and password do not meet registration requirements");
        }
        String normalized = normalizeEmail(email);
        if (accounts.existsByEmail(normalized)) throw new DataIntegrityViolationException("Account already exists");
        // No role input: public registration cannot provision doctors or administrators.
        Account account = new Account(name.trim(), normalized, passwords.encode(password), Account.Role.PATIENT);
        com.mediway.backend.entity.User profile = new com.mediway.backend.entity.User();
        profile.setName(name.trim()); profile.setEmail(normalized); profile.setRole(com.mediway.backend.entity.User.Role.PATIENT);
        if(phone!=null && phone.length()>20)throw new IllegalArgumentException("Invalid phone");
        profile.setPhone(phone);
        profile.setPassword("{managed-account}");
        account.setProfileId(patients.saveAndFlush(profile).getId());
        return accounts.saveAndFlush(account);
    }
    @Transactional
    public Account provision(String name, String email, String password, Account.Role role, String specialization) {
        if (role == Account.Role.PATIENT) return registerPatient(name, email, password);
        if (name == null || name.isBlank() || name.length() > 100 || password == null || password.length() < 8
            || password.getBytes(StandardCharsets.UTF_8).length > 72) throw new IllegalArgumentException("Invalid account details");
        String normalized = normalizeEmail(email);
        if (accounts.existsByEmail(normalized)) throw new DataIntegrityViolationException("Account already exists");
        Account account = new Account(name.trim(), normalized, passwords.encode(password), role);
        if (role == Account.Role.DOCTOR) {
            if (specialization == null || specialization.isBlank()) throw new IllegalArgumentException("Specialization is required");
            com.mediway.backend.entity.Doctor doctor = new com.mediway.backend.entity.Doctor();
            doctor.setName(name.trim()); doctor.setEmail(normalized); doctor.setPassword("{managed-account}"); doctor.setSpecialization(specialization);
            account.setProfileId(doctors.saveAndFlush(doctor).getId());
        }
        return accounts.saveAndFlush(account);
    }
    @Transactional(readOnly = true)
    public AccountPrincipal loadPrincipal(String email) {
        return accounts.findByEmail(normalizeEmail(email)).filter(Account::isEnabled).map(AccountPrincipal::from)
            .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
    }
    @Transactional
    public void changePassword(Long id,String current,String replacement) {
        Account account=current(id);
        if (!passwords.matches(current,account.getPasswordHash())) throw new org.springframework.security.authentication.BadCredentialsException("Invalid credentials");
        if(replacement.length()<8 || replacement.getBytes(StandardCharsets.UTF_8).length>72)throw new IllegalArgumentException("Password must be 8 characters or more and at most 72 UTF-8 bytes");
        account.changePassword(passwords.encode(replacement));accounts.save(account);
    }
    public Account current(Long id) { return accounts.findById(id).orElseThrow(() -> new UsernameNotFoundException("Invalid account")); }
    private static String normalizeEmail(String email) {
        if (email == null) throw new IllegalArgumentException("Email is required");
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || normalized.chars().anyMatch(Character::isWhitespace) || !normalized.matches("[^@]+@[^@]+[.][^@]+")) {
            throw new IllegalArgumentException("A valid email is required");
        }
        return normalized;
    }
}

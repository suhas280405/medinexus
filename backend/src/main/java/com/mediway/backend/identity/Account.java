package com.mediway.backend.identity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

/**
 * Single authentication identity per person.
 * <p>
 * Note on IDs: {@code id} is the authentication account identifier ({@code accountId}),
 * whereas {@code profileId} points to {@code users.id} for PATIENT or {@code doctors.id} for DOCTOR
 * (and is {@code null} for ADMIN). Never interchange {@code accountId} and {@code profileId}.
 */
@Entity
@Table(name = "accounts", uniqueConstraints = @UniqueConstraint(name = "uk_accounts_email", columnNames = "email"))
public class Account {
    public enum Role { PATIENT, DOCTOR, ADMIN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 254)
    private String email;

    @JsonIgnore
    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;

    private boolean enabled = true;

    @JsonIgnore
    private Long profileId;

    protected Account() { }

    Account(String name, String email, String passwordHash, Role role) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    @JsonIgnore public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public boolean isEnabled() { return enabled; }
    public Long getProfileId() { return profileId; }

    public void disable() { enabled = false; }
    public void changePassword(String hash) { passwordHash = hash; }
    public void rename(String value) { name = value; }
    void setProfileId(Long profileId) { this.profileId = profileId; }
}

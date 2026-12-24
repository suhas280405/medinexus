package com.mediway.backend.account;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

/** One authentication identity per person; legacy profile IDs are not account IDs. */
@Entity
@Table(name = "accounts", uniqueConstraints = @UniqueConstraint(name = "uk_accounts_email", columnNames = "email"))
public class Account {
    public enum Role { PATIENT, DOCTOR, ADMIN }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(nullable = false, length = 254)
    private String email;
    @JsonIgnore
    @Column(nullable = false, length = 100)
    private String passwordHash;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    private Role role;
    private boolean enabled = true;
    public boolean isEnabled() { return enabled; }
    public void disable() { enabled = false; }
    public void changePassword(String hash) { passwordHash = hash; }
    public void rename(String value) { name = value; }
    @JsonIgnore
    private Long profileId;
    public Long getProfileId() { return profileId; }
    void setProfileId(Long profileId) { this.profileId = profileId; }
    protected Account() { }
    Account(String name, String email, String passwordHash, Role role) {
        this.name = name; this.email = email; this.passwordHash = passwordHash; this.role = role;
    }
    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    @JsonIgnore public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
}

package com.mediway.backend.account;

import java.util.Collection;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Carries a stable account ID for ownership checks, not an identity supplied by a client. */
public record AccountPrincipal(Long accountId, String email, @JsonIgnore String passwordHash, Account.Role role, Long profileId)
        implements UserDetails {
    public AccountPrincipal(Long id, String email, String hash, Account.Role role) { this(id, email, hash, role, null); }
    public static AccountPrincipal from(Account account) {
        return new AccountPrincipal(account.getId(), account.getEmail(), account.getPasswordHash(), account.getRole(), account.getProfileId());
    }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return java.util.List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
    @Override @JsonIgnore public String getPassword() { return passwordHash; }
    @Override public String getUsername() { return email; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return true; }
}

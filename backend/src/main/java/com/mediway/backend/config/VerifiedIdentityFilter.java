package com.mediway.backend.config;

import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.identity.AccountRepository;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Revalidates the session principal against the database on every request and strips client X-User-Id headers. */
class VerifiedIdentityFilter extends OncePerRequestFilter {
    private final AccountRepository accounts;
    VerifiedIdentityFilter(AccountRepository accounts) { this.accounts = accounts; }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            var account = accounts.findById(principal.accountId());
            if (account.isEmpty() || !account.get().isEnabled() || account.get().getRole() != principal.role()
                || !account.get().getPasswordHash().equals(principal.passwordHash())) {
                if (request.getSession(false) != null) request.getSession(false).invalidate();
                SecurityContextHolder.clearContext();
                response.sendError(401);
                return;
            }
        }
        String id = authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal
            && principal.profileId() != null ? principal.profileId().toString() : null;
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override public String getHeader(String name) { return name.equalsIgnoreCase("X-User-Id") ? id : super.getHeader(name); }
            @Override public Enumeration<String> getHeaders(String name) {
                return name.equalsIgnoreCase("X-User-Id") ? Collections.enumeration(id == null ? List.of() : List.of(id)) : super.getHeaders(name);
            }
        }, response);
    }
}

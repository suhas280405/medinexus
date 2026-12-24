package com.mediway.backend.identity;

import com.mediway.backend.identity.IdentityDtos.AuthUserResponse;
import com.mediway.backend.identity.IdentityDtos.LoginRequest;
import com.mediway.backend.identity.IdentityDtos.PasswordChangeRequest;
import com.mediway.backend.identity.IdentityDtos.RegistrationRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/auth", "/api/v1/auth"})
public class SessionAuthController {
    private final HttpSessionCsrfTokenRepository csrfTokens;
    private final AccountService accounts;
    private final AuthenticationManager manager;
    private final HttpSessionSecurityContextRepository contexts;

    public SessionAuthController(
            AccountService accounts,
            AuthenticationManager manager,
            HttpSessionSecurityContextRepository contexts,
            HttpSessionCsrfTokenRepository csrfTokens) {
        this.csrfTokens = csrfTokens;
        this.accounts = accounts;
        this.manager = manager;
        this.contexts = contexts;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken csrf) {
        return Map.of("token", csrf.getToken());
    }

    @PostMapping("/register")
    public ResponseEntity<AuthUserResponse> register(@Valid @RequestBody RegistrationRequest request) {
        Account account = accounts.registerPatient(
                request.fullName(), request.email(), request.password(), request.phone());
        return ResponseEntity.status(201)
                .body(AuthUserResponse.from(AccountPrincipal.from(account), account.getName()));
    }

    @PostMapping("/login")
    public AuthUserResponse login(
            @Valid @RequestBody LoginRequest credentials,
            HttpServletRequest request,
            HttpServletResponse response) {
        Authentication authentication = manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(
                        credentials.email().trim().toLowerCase(Locale.ROOT),
                        credentials.password()));
        request.getSession(true);
        request.changeSessionId();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        // A successful login starts a new CSRF token lifecycle.
        csrfTokens.saveToken(null, request, response);
        return me(authentication);
    }

    @GetMapping("/me")
    public AuthUserResponse me(Authentication authentication) {
        AccountPrincipal principal = (AccountPrincipal) authentication.getPrincipal();
        Account account = accounts.current(principal.accountId());
        return AuthUserResponse.from(principal, account.getName());
    }

    @PostMapping("/logout")
    public Map<String, Boolean> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return Map.of("success", true);
    }

    @PostMapping("/change-password")
    public Map<String, Boolean> change(
            @Valid @RequestBody PasswordChangeRequest input,
            Authentication authentication,
            HttpServletRequest request) {
        accounts.changePassword(
                ((AccountPrincipal) authentication.getPrincipal()).accountId(),
                input.currentPassword(),
                input.newPassword());
        if (request.getSession(false) != null) {
            request.getSession(false).invalidate();
        }
        SecurityContextHolder.clearContext();
        return Map.of("success", true);
    }
}

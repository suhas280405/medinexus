package com.mediway.backend.account;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class SessionAuthController {
    private final org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository csrfTokens;
    private final AccountService accounts;
    private final AuthenticationManager manager;
    private final HttpSessionSecurityContextRepository contexts;
    public SessionAuthController(AccountService accounts, AuthenticationManager manager, HttpSessionSecurityContextRepository contexts, org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository csrfTokens) {
        this.csrfTokens=csrfTokens; this.accounts = accounts; this.manager = manager; this.contexts = contexts;
    }
    public record Registration(@NotBlank @Size(max=100) String fullName, @NotBlank @Email String email,
        @NotBlank @Size(min=8,max=72) String password, @Size(max=20) String phone) {}
    public record Login(@NotBlank @Email String email, @NotBlank String password) {}
    @GetMapping("/csrf") public Map<String,String> csrf(CsrfToken csrf) { return Map.of("token",csrf.getToken()); }
    @PostMapping("/register") public ResponseEntity<?> register(@Valid @RequestBody Registration request) {
        Account account = accounts.registerPatient(request.fullName(),request.email(),request.password(),request.phone());
        return ResponseEntity.status(201).body(view(AccountPrincipal.from(account),account.getName()));
    }
    @PostMapping("/login") public Map<String,Object> login(@Valid @RequestBody Login credentials, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(credentials.email().trim().toLowerCase(java.util.Locale.ROOT), credentials.password()));
        request.getSession(true); request.changeSessionId();
        var context = SecurityContextHolder.createEmptyContext(); context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context); contexts.saveContext(context,request,response);
        // A successful login starts a new CSRF token lifecycle.
        csrfTokens.saveToken(null,request,response);
        return me(authentication);
    }
    @GetMapping("/me") public Map<String,Object> me(Authentication authentication) {
        AccountPrincipal principal = (AccountPrincipal)authentication.getPrincipal();
        Account account = accounts.current(principal.accountId());
        return view(principal,account.getName());
    }
    @PostMapping("/logout") public Map<String,Boolean> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false); if (session != null) session.invalidate();
        SecurityContextHolder.clearContext(); return Map.of("success",true);
    }
    public record PasswordChange(@NotBlank String currentPassword,@NotBlank @Size(min=8,max=72) String newPassword) {}
    @PostMapping("/change-password") public Map<String,Boolean> change(@Valid @RequestBody PasswordChange input, Authentication authentication,HttpServletRequest request) {
        accounts.changePassword(((AccountPrincipal)authentication.getPrincipal()).accountId(),input.currentPassword(),input.newPassword());
        if (request.getSession(false)!=null) request.getSession(false).invalidate();SecurityContextHolder.clearContext();return Map.of("success",true);
    }
    private Map<String,Object> view(AccountPrincipal principal,String name) {
        return Map.of("success",true,"userId",principal.profileId() == null ? principal.accountId() : principal.profileId(),
            "id",principal.profileId() == null ? principal.accountId() : principal.profileId(),"accountId",principal.accountId(),
            "name",name,"fullName",name,"email",principal.email(),"role",principal.role().name());
    }
}

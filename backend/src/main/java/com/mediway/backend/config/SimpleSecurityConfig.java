package com.mediway.backend.config;

import com.mediway.backend.identity.AccountRepository;
import com.mediway.backend.identity.AccountService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.cors.*;

@Configuration
@EnableMethodSecurity
public class SimpleSecurityConfig {
    @Value("${app.frontend-url:http://localhost:5173}") private String frontendUrl;
    @Bean public BCryptPasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean public HttpSessionSecurityContextRepository contextRepository() { return new HttpSessionSecurityContextRepository(); }
    @Bean public HttpSessionCsrfTokenRepository csrfTokens() { return new HttpSessionCsrfTokenRepository(); }
    @Bean public AuthenticationManager authenticationManager(AccountService accounts, BCryptPasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(accounts::loadPrincipal);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
    @Bean public SecurityFilterChain filterChain(
            HttpSecurity http,
            HttpSessionSecurityContextRepository contexts,
            AccountRepository accounts,
            HttpSessionCsrfTokenRepository csrfTokens) throws Exception {
        http.cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .securityContext(context -> context.securityContextRepository(contexts).requireExplicitSave(true))
            .requestCache(cache -> cache.disable())
            .formLogin(form -> form.disable()).httpBasic(basic -> basic.disable())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req,res,e) -> { res.setStatus(401); res.setContentType("application/json"); res.getWriter().write("{\"message\":\"Authentication required\"}"); })
                .accessDeniedHandler((req,res,e) -> { res.setStatus(403); res.setContentType("application/json"); res.getWriter().write("{\"message\":\"Access denied\"}"); }))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/auth/csrf", "/api/v1/auth/csrf", "/actuator/health", "/error",
                        "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .requestMatchers(HttpMethod.POST, "/auth/register", "/auth/login", "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                .requestMatchers("/patients/login", "/patients/register", "/doctors/login", "/admin/login", "/auth/doctor-login", "/auth/admin-login").denyAll()
                .requestMatchers(HttpMethod.GET, "/doctors", "/doctors/{id}", "/doctors/{id}/slots", "/doctors/{id}/availability",
                        "/appointments/doctors", "/appointments/doctors/{id}",
                        "/api/v1/doctors", "/api/v1/doctors/{id}", "/api/v1/doctors/{id}/slots", "/api/v1/doctors/{id}/availability").permitAll()
                .requestMatchers(HttpMethod.PUT, "/doctors/{id}/availability", "/api/v1/doctors/{id}/availability").hasAnyRole("DOCTOR", "ADMIN")
                .requestMatchers("/auth/me", "/auth/logout", "/auth/change-password", "/api/v1/auth/me", "/api/v1/auth/logout", "/api/v1/auth/change-password").authenticated()
                .requestMatchers("/admin/**", "/reports/**", "/api/v1/admin/**", "/api/v1/reports/**").hasRole("ADMIN")
                .requestMatchers("/paypal/**", "/payments/**", "/profile/**", "/api/v1/payments/**", "/api/v1/receipts/**", "/api/v1/profile/**").hasRole("PATIENT")
                .requestMatchers("/appointments/**", "/appointments", "/medical-records/**", "/medical-records",
                        "/api/medical-records/**", "/api/medical-records", "/patients/**", "/patients",
                        "/api/patients/**", "/doctors/*/appointments",
                        "/api/v1/appointments/**", "/api/v1/appointments", "/api/v1/medical-records/**",
                        "/api/v1/medical-records", "/api/v1/patients/**", "/api/v1/patients", "/api/v1/doctors/*/appointments").authenticated()
                .anyRequest().denyAll())
            .addFilterAfter(new VerifiedIdentityFilter(accounts), AnonymousAuthenticationFilter.class)
            .logout(logout -> logout.disable());
        return http.build();
    }
    @Bean public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(java.util.List.of(frontendUrl));
        cors.setAllowedMethods(java.util.List.of("GET","POST","PUT","DELETE","OPTIONS"));
        cors.setAllowedHeaders(java.util.List.of("Content-Type", "X-CSRF-TOKEN", "Idempotency-Key"));
        cors.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors); return source;
    }
}

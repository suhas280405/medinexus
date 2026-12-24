package com.mediway.backend.security;

import com.mediway.backend.billing.BillingIntegrationException;
import com.mediway.backend.scheduling.SchedulingConflictException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
@Order(-100)
public class SecurityErrors {
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, String>> forbidden() {
        return ResponseEntity.status(403).body(Map.of("message", "Access denied"));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("message", "Invalid credentials"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> conflict() {
        return ResponseEntity.status(409).body(Map.of("message", "Account already exists or data conflicts"));
    }

    @ExceptionHandler(SchedulingConflictException.class)
    public ResponseEntity<Map<String, Object>> schedulingConflict(SchedulingConflictException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", 409);
        body.put("error", "Conflict");
        body.put("message", e.getMessage());
        body.put("reasonCode", e.getReasonCode());
        if (e.getDoctorId() != null) {
            body.put("doctorId", e.getDoctorId());
        }
        if (e.getDate() != null) {
            body.put("date", e.getDate());
        }
        if (e.getAvailableSlots() != null && !e.getAvailableSlots().isEmpty()) {
            body.put("availableSlots", e.getAvailableSlots());
        }
        return ResponseEntity.status(409).body(body);
    }

    @ExceptionHandler(BillingIntegrationException.class)
    public ResponseEntity<Map<String, Object>> billingProviderError(BillingIntegrationException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", 502);
        body.put("error", "Payment Provider Unavailable");
        body.put("message", e.getMessage());
        body.put("reasonCode", e.getReasonCode());
        return ResponseEntity.status(502).body(body);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> status(ResponseStatusException e) {
        String message = e.getReason() != null && !e.getReason().isBlank()
                ? e.getReason()
                : "Resource unavailable";
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", message));
    }
}

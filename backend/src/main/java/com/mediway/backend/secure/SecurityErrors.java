package com.mediway.backend.secure;

import java.util.Map;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
@Order(-100)
public class SecurityErrors {
    @ExceptionHandler(AccessDeniedException.class) public ResponseEntity<?> forbidden() {return ResponseEntity.status(403).body(Map.of("message","Access denied"));}
    @ExceptionHandler(AuthenticationException.class) public ResponseEntity<?> unauthorized() {return ResponseEntity.status(401).body(Map.of("message","Invalid credentials"));}
    @ExceptionHandler(DataIntegrityViolationException.class) public ResponseEntity<?> conflict() {return ResponseEntity.status(409).body(Map.of("message","Account already exists or data conflicts"));}
    @ExceptionHandler(ResponseStatusException.class) public ResponseEntity<?> status(ResponseStatusException e) {return ResponseEntity.status(e.getStatusCode()).body(Map.of("message","Resource unavailable"));}
}

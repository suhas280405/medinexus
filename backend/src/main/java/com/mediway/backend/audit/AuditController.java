package com.mediway.backend.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/admin/audit-events", "/api/v1/admin/audit-events"})
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private final AuditService audit;

    public AuditController(AuditService audit) {
        this.audit = audit;
    }

    @GetMapping
    public Page<AuditEvent> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) Long resourceId) {
        int clamped = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), clamped);
        if (resourceType != null && !resourceType.isBlank() && resourceId != null) {
            return audit.listForResource(resourceType.trim(), resourceId, pageable);
        }
        return audit.listRecent(pageable);
    }
}

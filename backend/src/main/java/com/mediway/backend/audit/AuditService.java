package com.mediway.backend.audit;

import com.mediway.backend.identity.AccountPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists immutable audit events and emits sanitized operational logs without
 * clinical content, patient PII, or provider credentials.
 */
@Service
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditEventRepository events;

    public AuditService(AuditEventRepository events) {
        this.events = events;
    }

    @Transactional
    public void record(
            AccountPrincipal actor,
            String action,
            String resourceType,
            Long resourceId,
            String outcome,
            String metadataSummary) {
        Long accountId = actor != null ? actor.accountId() : null;
        String role = actor != null && actor.role() != null ? actor.role().name() : "SYSTEM";
        String safeMeta = metadataSummary != null && metadataSummary.length() > 500
                ? metadataSummary.substring(0, 500)
                : metadataSummary;
        AuditEvent saved = events.save(new AuditEvent(
                accountId, role, action, resourceType, resourceId, outcome, null, safeMeta));
        log.info("audit_id={} action={} actor_account={} actor_role={} resource={}:{} outcome={}",
                saved != null ? saved.getId() : null, action, accountId, role, resourceType, resourceId, outcome);
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> listRecent(Pageable pageable) {
        return events.findAllByOrderByCreatedAtDescIdDesc(pageable);
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> listForResource(String resourceType, Long resourceId, Pageable pageable) {
        return events.findByResourceTypeAndResourceIdOrderByCreatedAtDescIdDesc(resourceType, resourceId, pageable);
    }
}

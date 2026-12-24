package com.mediway.backend.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    Page<AuditEvent> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);
    Page<AuditEvent> findByResourceTypeAndResourceIdOrderByCreatedAtDescIdDesc(
            String resourceType, Long resourceId, Pageable pageable);
}

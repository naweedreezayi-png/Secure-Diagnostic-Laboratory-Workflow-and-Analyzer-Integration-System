package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.AuditLogEntry;
import com.kabul.labworkflow.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Writes and reads the append-only audit log (REQ-4.7.2 - REQ-4.7.4).
 * {@link #record} runs in REQUIRES_NEW so an audit entry for a *denied* or
 * *failed* action is still committed even when the surrounding business
 * transaction is rolled back.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String actor, String action, String targetType, String targetId,
                        boolean allowed, String beforeState, String afterState, String traceId) {
        auditLogRepository.save(new AuditLogEntry(actor, action, targetType, targetId,
                allowed, beforeState, afterState, traceId));
    }

    /** Only a Security Auditor (or Administrator) may read the audit log (SRS 5.5). */
    @PreAuthorize("hasAnyRole('SECURITY_AUDITOR', 'ADMINISTRATOR')")
    public Page<AuditLogEntry> search(String actor, Instant from, Instant to, String targetId, Pageable pageable) {
        return auditLogRepository.search(actor, from, to, targetId, pageable);
    }
}

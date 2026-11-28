package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.AuditLogEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

/**
 * Append-only by convention: this interface deliberately exposes no
 * update/delete query methods beyond what JpaRepository provides for
 * internal use, and no REST controller ever calls delete/save-for-update
 * on this repository (REQ-4.7.3). Only {@code save} (insert) is used by
 * {@link com.kabul.labworkflow.service.AuditService}.
 * <p>
 * {@link #search} is paginated so a growing audit log never forces the
 * whole table to be loaded into memory for a single request.
 */
public interface AuditLogRepository extends JpaRepository<AuditLogEntry, Long> {

    @Query("select a from AuditLogEntry a where "
            + "(:actor is null or a.actorUsername = :actor) and "
            + "(:from is null or a.occurredAt >= :from) and "
            + "(:to is null or a.occurredAt <= :to) and "
            + "(:targetId is null or a.targetId = :targetId) "
            + "order by a.occurredAt desc")
    Page<AuditLogEntry> search(String actor, Instant from, Instant to, String targetId, Pageable pageable);
}

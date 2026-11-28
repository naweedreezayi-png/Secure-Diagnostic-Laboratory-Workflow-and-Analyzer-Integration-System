package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A single, immutable audit-log record (REQ-4.7.2 - REQ-4.7.4).
 * No repository method or REST endpoint may update or delete an existing
 * row; see {@link com.kabul.labworkflow.repository.AuditLogRepository} and
 * {@link com.kabul.labworkflow.security.AuditAspect}.
 */
@Entity
@Table(name = "audit_log_entry")
@Getter
@Setter
@NoArgsConstructor
public class AuditLogEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Instant occurredAt;

    @Column(nullable = false)
    private String actorUsername;

    @Column(nullable = false)
    private String action; // e.g. "VERIFY_RESULT", "RELEASE_RESULT", "CORRECT_RESULT"

    private String targetType; // e.g. "Result", "Specimen"
    private String targetId;

    @Column(nullable = false)
    private boolean allowed;

    @Column(length = 2000)
    private String beforeState;

    @Column(length = 2000)
    private String afterState;

    private String traceId; // Zipkin trace id, for correlation with distributed traces

    public AuditLogEntry(String actorUsername, String action, String targetType, String targetId,
                          boolean allowed, String beforeState, String afterState, String traceId) {
        this.occurredAt = Instant.now();
        this.actorUsername = actorUsername;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.allowed = allowed;
        this.beforeState = beforeState;
        this.afterState = afterState;
        this.traceId = traceId;
    }
}

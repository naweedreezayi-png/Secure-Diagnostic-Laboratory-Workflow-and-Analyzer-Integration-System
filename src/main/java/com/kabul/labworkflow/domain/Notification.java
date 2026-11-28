package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * An in-app notification, primarily raised by
 * {@link com.kabul.labworkflow.service.SlaMonitorService} when a specimen
 * has stayed in one workflow stage longer than its test's turnaround
 * target, but also usable for any other alert (QC failure spikes, etc.).
 * Pushed live to connected clients over WebSocket and also queryable via
 * REST for anyone who reconnects later.
 */
@Entity
@Table(name = "notification")
@Getter
@Setter
@NoArgsConstructor
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String severity; // INFO | WARNING | CRITICAL

    @Column(nullable = false)
    private String category; // SLA_BREACH | QC_FAILURE | SYSTEM

    @Column(nullable = false, length = 1000)
    private String message;

    private String relatedSpecimenBarcode;

    /** Role that should see this notification, or null for "everyone". */
    private String targetRole;

    @Column(nullable = false)
    private boolean acknowledged = false;

    @Column(nullable = false)
    private Instant createdAt;

    public Notification(String severity, String category, String message,
                         String relatedSpecimenBarcode, String targetRole) {
        this.severity = severity;
        this.category = category;
        this.message = message;
        this.relatedSpecimenBarcode = relatedSpecimenBarcode;
        this.targetRole = targetRole;
        this.createdAt = Instant.now();
    }
}

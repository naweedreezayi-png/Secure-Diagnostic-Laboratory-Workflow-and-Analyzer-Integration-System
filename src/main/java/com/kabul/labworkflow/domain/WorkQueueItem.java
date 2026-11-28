package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Routes a received specimen to the correct analyzer / manual bench work
 * queue, keyed by the ordered test's specimen type (REQ-4.3.1).
 */
@Entity
@Table(name = "work_queue_item")
@Getter
@Setter
@NoArgsConstructor
public class WorkQueueItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    private Specimen specimen;

    /** Logical queue name, e.g. "HEMATOLOGY", "CHEMISTRY", "MANUAL_BENCH". */
    @Column(nullable = false)
    private String queueName;

    private boolean claimed = false;
    private String claimedByAnalyzerId;

    @Column(nullable = false)
    private Instant enqueuedAt;

    public WorkQueueItem(Specimen specimen, String queueName) {
        this.specimen = specimen;
        this.queueName = queueName;
        this.enqueuedAt = Instant.now();
    }
}

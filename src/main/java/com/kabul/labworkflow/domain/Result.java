package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The current, authoritative state of a test result for a specimen.
 * {@link #currentValue} always reflects the latest accepted value; every
 * prior value is preserved, immutable, in {@link #versions}
 * (REQ-4.6.1 - REQ-4.6.3).
 */
@Entity
@Table(name = "result")
@Getter
@Setter
@NoArgsConstructor
public class Result {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    private Specimen specimen;

    @Column(nullable = false)
    private String analyzerId;

    @Column(nullable = false)
    private String currentValue;

    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WorkflowState state; // QC_PENDING, QC_FAILED, PENDING_VERIFICATION, VERIFIED, RELEASED, AMENDED

    private String qcFailureReason;

    private String verifiedByUsername;
    private Instant verifiedAt;
    private Instant releasedAt;

    /** Base64 RSA signature over the verify action, for non-repudiation. */
    @Column(length = 512)
    private String verificationSignature;

    /** Base64 RSA signature over the release action, for non-repudiation. */
    @Column(length = 512)
    private String releaseSignature;

    private boolean amended = false;

    @Column(nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "result", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ResultVersion> versions = new ArrayList<>();

    public Result(Specimen specimen, String analyzerId, String currentValue, String unit) {
        this.specimen = specimen;
        this.analyzerId = analyzerId;
        this.currentValue = currentValue;
        this.unit = unit;
        this.state = WorkflowState.QC_PENDING;
        this.createdAt = Instant.now();
    }
}

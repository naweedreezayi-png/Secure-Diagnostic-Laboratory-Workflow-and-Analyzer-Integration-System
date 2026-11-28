package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A physical specimen tied to a {@link LabOrder}, tracked by a unique
 * barcode through its full chain of custody (REQ-4.2.1 - REQ-4.2.4) and
 * through the workflow state machine (WorkflowState).
 */
@Entity
@Table(name = "specimen")
@Getter
@Setter
@NoArgsConstructor
public class Specimen {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String barcode;

    @ManyToOne(optional = false)
    private LabOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WorkflowState state = WorkflowState.ORDERED;

    @Column(nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "specimen", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CustodyEvent> custodyEvents = new ArrayList<>();

    public Specimen(String barcode, LabOrder order) {
        this.barcode = barcode;
        this.order = order;
        this.createdAt = Instant.now();
    }
}

package com.kabul.labworkflow.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A single chain-of-custody scan event for a specimen (REQ-4.2.2).
 * The full ordered list of events for a specimen is its custody history
 * (REQ-4.2.4); {@link com.kabul.labworkflow.service.SpecimenService}
 * rejects out-of-sequence or gapped scans (REQ-4.2.3).
 */
@Entity
@Table(name = "custody_event")
@Getter
@Setter
@NoArgsConstructor
public class CustodyEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // @JsonIgnore breaks the Specimen <-> CustodyEvent cycle: Specimen
    // already carries this event inside its own custodyEvents list, so the
    // back-reference would otherwise make Jackson recurse forever when
    // serializing a Specimen (or a list of CustodyEvent) to JSON.
    @JsonIgnore
    @ManyToOne(optional = false)
    private Specimen specimen;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WorkflowState stage;

    @Column(nullable = false)
    private String actorUsername;

    @Column(nullable = false)
    private Instant occurredAt;

    private String location;

    public CustodyEvent(Specimen specimen, WorkflowState stage, String actorUsername, String location) {
        this.specimen = specimen;
        this.stage = stage;
        this.actorUsername = actorUsername;
        this.location = location;
        this.occurredAt = Instant.now();
    }
}

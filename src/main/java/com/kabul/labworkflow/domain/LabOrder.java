package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A laboratory order placed by a clinician for a patient.
 * Implements REQ-4.2.* (order/specimen management).
 */
@Entity
@Table(name = "lab_order")
@Getter
@Setter
@NoArgsConstructor
public class LabOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String orderNumber;

    /** Synthetic identifier only - no real patient data is used (SRS 2.7). */
    @Column(nullable = false)
    private String patientReference;

    /**
     * Optional username of a PATIENT-role account allowed to view this
     * order's released results through the patient portal. Null means no
     * portal account is linked yet (SRS enhancement: patient portal).
     */
    private String patientUsername;

    @Column(nullable = false)
    private String orderingClinician;

    @ManyToOne(optional = false)
    private TestDefinition testDefinition;

    @Column(nullable = false)
    private Instant createdAt;

    public LabOrder(String orderNumber, String patientReference, String orderingClinician,
                     TestDefinition testDefinition) {
        this.orderNumber = orderNumber;
        this.patientReference = patientReference;
        this.orderingClinician = orderingClinician;
        this.testDefinition = testDefinition;
        this.createdAt = Instant.now();
    }
}

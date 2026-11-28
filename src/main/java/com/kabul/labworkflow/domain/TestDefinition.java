package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A catalog entry describing a test that can be ordered.
 * Implements REQ-4.1.1 - REQ-4.1.3.
 */
@Entity
@Table(name = "test_definition")
@Getter
@Setter
@NoArgsConstructor
public class TestDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String testCode;

    @Column(nullable = false)
    private String testName;

    @Column(nullable = false)
    private String specimenType;

    private String referenceRangeLow;
    private String referenceRangeHigh;
    private String unit;

    /** Target turnaround time, in minutes, from collection to release. */
    private int turnaroundTargetMinutes;

    private boolean active = true;

    public TestDefinition(String testCode, String testName, String specimenType,
                           String referenceRangeLow, String referenceRangeHigh,
                           String unit, int turnaroundTargetMinutes) {
        this.testCode = testCode;
        this.testName = testName;
        this.specimenType = specimenType;
        this.referenceRangeLow = referenceRangeLow;
        this.referenceRangeHigh = referenceRangeHigh;
        this.unit = unit;
        this.turnaroundTargetMinutes = turnaroundTargetMinutes;
    }
}

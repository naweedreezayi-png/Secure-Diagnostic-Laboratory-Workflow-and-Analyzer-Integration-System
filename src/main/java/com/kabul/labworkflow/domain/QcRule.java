package com.kabul.labworkflow.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A configurable quality-control rule evaluated against an incoming result
 * before it can proceed to verification (REQ-4.4.1 - REQ-4.4.3).
 * Three rule types are supported for the course demo (see SRS Appendix C,
 * TBD-1 for the full target rule set):
 * <ul>
 *   <li>RANGE - result_value must fall within [minValue, maxValue]</li>
 *   <li>DELTA - |result_value - previous_value_for_same_test_and_patient| must
 *       not exceed maxDelta</li>
 *   <li>STATISTICAL - a lightweight, dependency-free anomaly check: the
 *       result's z-score against the historical mean/standard deviation of
 *       previously released results for the same test must not exceed
 *       {@link #maxZScore}. This is a simple statistical substitute for a
 *       full machine-learning anomaly detector, appropriate for a course
 *       project - see {@link com.kabul.labworkflow.service.QcService}.</li>
 * </ul>
 */
@Entity
@Table(name = "qc_rule")
@Getter
@Setter
@NoArgsConstructor
public class QcRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String testCode;

    @Column(nullable = false)
    private String ruleType; // RANGE | DELTA | STATISTICAL

    private Double minValue;
    private Double maxValue;
    private Double maxDelta;
    private Double maxZScore;

    private boolean active = true;

    public QcRule(String testCode, String ruleType, Double minValue, Double maxValue, Double maxDelta) {
        this.testCode = testCode;
        this.ruleType = ruleType;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.maxDelta = maxDelta;
    }

    public QcRule(String testCode, String ruleType, Double maxZScore) {
        this.testCode = testCode;
        this.ruleType = ruleType;
        this.maxZScore = maxZScore;
    }
}

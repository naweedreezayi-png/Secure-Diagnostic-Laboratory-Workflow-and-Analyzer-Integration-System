package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.QcRule;
import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.repository.QcRuleRepository;
import com.kabul.labworkflow.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Evaluates configured QC rules against an incoming result before it may
 * proceed to verification (REQ-4.4.1 - REQ-4.4.3). Supports RANGE, DELTA,
 * and a lightweight STATISTICAL (z-score) anomaly check - see
 * {@link QcRule} for the semantics of each.
 */
@Service
@RequiredArgsConstructor
public class QcService {

    /** Minimum sample size before the statistical rule is applied at all. */
    private static final int MIN_SAMPLE_SIZE_FOR_STATS = 5;

    private final QcRuleRepository qcRuleRepository;
    private final ResultRepository resultRepository;

    public record QcOutcome(boolean passed, String failureReason) {
        static QcOutcome pass() {
            return new QcOutcome(true, null);
        }
        static QcOutcome fail(String reason) {
            return new QcOutcome(false, reason);
        }
    }

    public QcOutcome evaluate(String testCode, String patientReference, double numericValue) {
        List<QcRule> rules = qcRuleRepository.findByTestCodeAndActiveTrue(testCode);
        for (QcRule rule : rules) {
            QcOutcome outcome = switch (rule.getRuleType().toUpperCase()) {
                case "RANGE" -> evaluateRange(rule, numericValue);
                case "DELTA" -> evaluateDelta(rule, testCode, patientReference, numericValue);
                case "STATISTICAL" -> evaluateStatistical(rule, testCode, numericValue);
                default -> QcOutcome.pass();
            };
            if (!outcome.passed()) {
                return outcome;
            }
        }
        return QcOutcome.pass();
    }

    private QcOutcome evaluateRange(QcRule rule, double numericValue) {
        if (rule.getMinValue() != null && numericValue < rule.getMinValue()) {
            return QcOutcome.fail("Value " + numericValue + " below minimum " + rule.getMinValue());
        }
        if (rule.getMaxValue() != null && numericValue > rule.getMaxValue()) {
            return QcOutcome.fail("Value " + numericValue + " above maximum " + rule.getMaxValue());
        }
        return QcOutcome.pass();
    }

    private QcOutcome evaluateDelta(QcRule rule, String testCode, String patientReference, double numericValue) {
        if (rule.getMaxDelta() == null) {
            return QcOutcome.pass();
        }
        Optional<Result> previous = findPreviousResultForPatient(testCode, patientReference);
        if (previous.isPresent()) {
            double delta = Math.abs(numericValue - safeParse(previous.get().getCurrentValue()));
            if (delta > rule.getMaxDelta()) {
                return QcOutcome.fail("Delta " + delta + " exceeds max allowed " + rule.getMaxDelta());
            }
        }
        return QcOutcome.pass();
    }

    /**
     * Simple statistical anomaly check: flags a result whose z-score
     * (distance from the historical mean, in standard deviations) exceeds
     * {@link QcRule#getMaxZScore()}. Uses every previously released result
     * for the same test as the reference population. Deliberately skipped
     * when fewer than {@link #MIN_SAMPLE_SIZE_FOR_STATS} historical points
     * exist, since a mean/stddev from a tiny sample is not meaningful.
     */
    private QcOutcome evaluateStatistical(QcRule rule, String testCode, double numericValue) {
        if (rule.getMaxZScore() == null) {
            return QcOutcome.pass();
        }
        List<Double> history = resultRepository.findAll().stream()
                .filter(r -> r.getSpecimen().getOrder().getTestDefinition().getTestCode().equals(testCode))
                .filter(r -> r.getReleasedAt() != null)
                .map(r -> safeParse(r.getCurrentValue()))
                .toList();
        if (history.size() < MIN_SAMPLE_SIZE_FOR_STATS) {
            return QcOutcome.pass();
        }
        double mean = history.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double variance = history.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0.0);
        double stdDev = Math.sqrt(variance);
        if (stdDev == 0.0) {
            return QcOutcome.pass(); // no variance in history - cannot compute a meaningful z-score
        }
        double zScore = Math.abs(numericValue - mean) / stdDev;
        if (zScore > rule.getMaxZScore()) {
            return QcOutcome.fail(String.format(
                    "Statistical outlier: z-score %.2f exceeds max allowed %.2f (mean=%.2f, stdDev=%.2f, n=%d)",
                    zScore, rule.getMaxZScore(), mean, stdDev, history.size()));
        }
        return QcOutcome.pass();
    }

    private Optional<Result> findPreviousResultForPatient(String testCode, String patientReference) {
        // Simplified for the course demo: a production implementation would
        // query by patient + test code across historical, released results.
        return resultRepository.findAll().stream()
                .filter(r -> r.getSpecimen().getOrder().getTestDefinition().getTestCode().equals(testCode))
                .filter(r -> r.getSpecimen().getOrder().getPatientReference().equals(patientReference))
                .filter(r -> r.getReleasedAt() != null)
                .reduce((first, second) -> second); // most recently inserted
    }

    private double safeParse(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}

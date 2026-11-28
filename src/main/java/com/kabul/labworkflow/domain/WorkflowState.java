package com.kabul.labworkflow.domain;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The specimen / result lifecycle state machine described in the SRS,
 * Appendix B, and enforced by {@link com.kabul.labworkflow.service.WorkflowStateMachine}.
 * <p>
 * Ordered -&gt; Collected -&gt; InTransit -&gt; Received -&gt; InAnalysis -&gt; QcPending
 * -&gt; (QcPassed -&gt; PendingVerification | QcFailed)
 * -&gt; PendingVerification -&gt; Verified -&gt; Released -&gt; (Amended)*
 * <p>
 * Enforcing this table server-side satisfies REQ-4.5.4 (reject any transition
 * that skips a required stage).
 * <p>
 * The same enum is shared by two entities tracking two halves of one
 * conceptual lifecycle: {@link Specimen#getState()} covers the physical
 * custody/analysis stages (Ordered .. QcPending/QcFailed), while
 * {@link Result#getState()} covers the data-quality and release stages
 * (QcPending .. Amended). They are tracked separately because a single
 * specimen can, in principle, carry more than one result.
 */
public enum WorkflowState {
    ORDERED,
    COLLECTED,
    IN_TRANSIT,
    RECEIVED,
    IN_ANALYSIS,
    QC_PENDING,
    QC_FAILED,
    PENDING_VERIFICATION,
    VERIFIED,
    RELEASED,
    AMENDED;

    private static final Map<WorkflowState, Set<WorkflowState>> ALLOWED = new EnumMap<>(WorkflowState.class);

    static {
        ALLOWED.put(ORDERED, EnumSet.of(COLLECTED));
        ALLOWED.put(COLLECTED, EnumSet.of(IN_TRANSIT));
        ALLOWED.put(IN_TRANSIT, EnumSet.of(RECEIVED));
        ALLOWED.put(RECEIVED, EnumSet.of(IN_ANALYSIS));
        ALLOWED.put(IN_ANALYSIS, EnumSet.of(QC_PENDING));
        ALLOWED.put(QC_PENDING, EnumSet.of(PENDING_VERIFICATION, QC_FAILED));
        // A QC-failed result may be re-queued for analysis after supervisor review.
        ALLOWED.put(QC_FAILED, EnumSet.of(IN_ANALYSIS));
        // A verifier may reject a result that is pending verification (back to QC_FAILED),
        // after which it can be re-queued for analysis like any QC-failed result.
        ALLOWED.put(PENDING_VERIFICATION, EnumSet.of(VERIFIED, QC_FAILED));
        ALLOWED.put(VERIFIED, EnumSet.of(RELEASED));
        ALLOWED.put(RELEASED, EnumSet.of(AMENDED));
        ALLOWED.put(AMENDED, EnumSet.of(AMENDED));
    }

    public boolean canTransitionTo(WorkflowState target) {
        return ALLOWED.getOrDefault(this, EnumSet.noneOf(WorkflowState.class)).contains(target);
    }
}

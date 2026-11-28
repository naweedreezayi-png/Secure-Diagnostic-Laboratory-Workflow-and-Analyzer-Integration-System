package com.kabul.labworkflow;

import com.kabul.labworkflow.domain.WorkflowState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain unit tests of the transition table itself (REQ-4.5.4), in addition
 * to {@link WorkflowStateMachineTest}.
 */
class WorkflowStateTableTest {

    @Test
    void qcFailedResultCanBeRequeuedForAnalysis() {
        assertTrue(WorkflowState.QC_FAILED.canTransitionTo(WorkflowState.IN_ANALYSIS));
    }

    @Test
    void qcFailedResultCannotBeVerifiedOrReleased() {
        assertFalse(WorkflowState.QC_FAILED.canTransitionTo(WorkflowState.PENDING_VERIFICATION));
        assertFalse(WorkflowState.QC_FAILED.canTransitionTo(WorkflowState.VERIFIED));
        assertFalse(WorkflowState.QC_FAILED.canTransitionTo(WorkflowState.RELEASED));
    }

    @Test
    void releasedResultCanOnlyBeAmended() {
        for (WorkflowState target : WorkflowState.values()) {
            boolean expected = target == WorkflowState.AMENDED;
            assertTrue(WorkflowState.RELEASED.canTransitionTo(target) == expected,
                    "RELEASED -> " + target);
        }
    }

    @Test
    void aPendingResultCanBeRejectedBackToQcFailed() {
        assertTrue(WorkflowState.PENDING_VERIFICATION.canTransitionTo(WorkflowState.QC_FAILED));
        assertFalse(WorkflowState.PENDING_VERIFICATION.canTransitionTo(WorkflowState.RELEASED));
    }

    @Test
    void amendedResultCanBeAmendedAgain() {
        assertTrue(WorkflowState.AMENDED.canTransitionTo(WorkflowState.AMENDED));
    }

    @Test
    void onlyAmendedMayStayInItsOwnState() {
        for (WorkflowState state : WorkflowState.values()) {
            boolean expected = state == WorkflowState.AMENDED;
            assertTrue(state.canTransitionTo(state) == expected, state + " -> " + state);
        }
    }

    @Test
    void nothingMovesBackToOrdered() {
        for (WorkflowState state : WorkflowState.values()) {
            assertFalse(state.canTransitionTo(WorkflowState.ORDERED), state + " -> ORDERED");
        }
    }

    @Test
    void eachNormalStepHasExactlyOneForwardPathUntilQc() {
        assertTrue(WorkflowState.ORDERED.canTransitionTo(WorkflowState.COLLECTED));
        assertFalse(WorkflowState.ORDERED.canTransitionTo(WorkflowState.RECEIVED));
        assertFalse(WorkflowState.COLLECTED.canTransitionTo(WorkflowState.RECEIVED));
        assertFalse(WorkflowState.IN_TRANSIT.canTransitionTo(WorkflowState.IN_ANALYSIS));
    }
}

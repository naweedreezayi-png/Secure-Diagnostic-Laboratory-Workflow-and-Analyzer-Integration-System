package com.kabul.labworkflow;

import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.IllegalWorkflowTransitionException;
import com.kabul.labworkflow.service.WorkflowStateMachine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for the central workflow state machine (REQ-4.5.4). These are
 * plain unit tests with no Spring context, matching SRS 5.4 ("QC rules and
 * workflow transitions should be unit-testable independent of the
 * transport layer").
 */
class WorkflowStateMachineTest {

    private final WorkflowStateMachine machine = new WorkflowStateMachine();

    @Test
    void allowsEachLegalStepInSequence() {
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.ORDERED, WorkflowState.COLLECTED));
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.COLLECTED, WorkflowState.IN_TRANSIT));
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.IN_TRANSIT, WorkflowState.RECEIVED));
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.RECEIVED, WorkflowState.IN_ANALYSIS));
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.PENDING_VERIFICATION, WorkflowState.VERIFIED));
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.VERIFIED, WorkflowState.RELEASED));
    }

    @Test
    void rejectsSkippingAStage() {
        // Received -> Released directly must be rejected (REQ-4.5.4 example).
        assertThrows(IllegalWorkflowTransitionException.class,
                () -> machine.validateTransition(WorkflowState.RECEIVED, WorkflowState.RELEASED));
    }

    @Test
    void rejectsReleasingBeforeVerification() {
        assertThrows(IllegalWorkflowTransitionException.class,
                () -> machine.validateTransition(WorkflowState.PENDING_VERIFICATION, WorkflowState.RELEASED));
    }

    @Test
    void allowsCorrectionAfterRelease() {
        assertDoesNotThrow(() -> machine.validateTransition(WorkflowState.RELEASED, WorkflowState.AMENDED));
    }
}

package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.IllegalWorkflowTransitionException;
import org.springframework.stereotype.Component;

/**
 * Centralizes workflow-transition validation (SRS 5.4: "workflow-state rules
 * should be centralized in a single state-machine component"). Every service
 * that advances a specimen or result through the lifecycle must go through
 * this class rather than setting state fields directly, so REQ-4.5.4 (reject
 * any transition that skips a required stage) is enforced in exactly one
 * place.
 */
@Component
public class WorkflowStateMachine {

    public void validateTransition(WorkflowState from, WorkflowState to) {
        if (!from.canTransitionTo(to)) {
            throw new IllegalWorkflowTransitionException(
                    "Illegal workflow transition: " + from + " -> " + to);
        }
    }
}

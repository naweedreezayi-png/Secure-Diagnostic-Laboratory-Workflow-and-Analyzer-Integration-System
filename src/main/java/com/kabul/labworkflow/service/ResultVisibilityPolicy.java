package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;

import java.util.EnumSet;
import java.util.Set;

/**
 * The single source of truth for "which results may ever be exposed to an
 * external reader" (REQ-4.8.2: the GraphQL API - and, by the same rule,
 * every other read surface: PDF report, FHIR export, patient portal - must
 * expose only verified/released/amended results, never pending or
 * QC-failed ones).
 * <p>
 * Every read-only export surface MUST call {@link #requireVisible} (or
 * check {@link #isVisible}) before returning result data. Centralizing
 * this here means a new export format can never silently reintroduce the
 * information-disclosure bug of checking state in only one of several
 * places.
 */
public final class ResultVisibilityPolicy {

    public static final Set<WorkflowState> VISIBLE_STATES =
            EnumSet.of(WorkflowState.VERIFIED, WorkflowState.RELEASED, WorkflowState.AMENDED);

    private ResultVisibilityPolicy() {
    }

    public static boolean isVisible(Result result) {
        return VISIBLE_STATES.contains(result.getState());
    }

    /** Throws if the result exists but is not yet visible, or does not exist at all. */
    public static void requireVisible(Result result) {
        if (result == null || !isVisible(result)) {
            // Deliberately the same exception/message as "not found" - a pending
            // result must not be distinguishable from a nonexistent one to an
            // unauthorized caller (avoids leaking existence via a different
            // error message/status).
            throw new UnknownSpecimenOrOrderException("No visible result for that id.");
        }
    }
}

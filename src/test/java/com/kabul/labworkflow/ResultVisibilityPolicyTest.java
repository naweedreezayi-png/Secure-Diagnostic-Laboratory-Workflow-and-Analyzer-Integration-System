package com.kabul.labworkflow;

import com.kabul.labworkflow.domain.LabOrder;
import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.service.ResultVisibilityPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain unit tests (no Spring context) for REQ-4.8.2 / REQ-4.8.6: a pending,
 * QC-failed or otherwise unverified result must never be visible outside
 * the laboratory.
 */
class ResultVisibilityPolicyTest {

    private static Result resultIn(WorkflowState state) {
        LabOrder order = new LabOrder("ORD-TEST0001", "PT-0001", "clinician1", null);
        Specimen specimen = new Specimen("SPX-TEST000001", order);
        Result result = new Result(specimen, "ANALYZER-1", "95", "mg/dL");
        result.setState(state);
        return result;
    }

    @Test
    void verifiedReleasedAndAmendedResultsAreVisible() {
        assertTrue(ResultVisibilityPolicy.isVisible(resultIn(WorkflowState.VERIFIED)));
        assertTrue(ResultVisibilityPolicy.isVisible(resultIn(WorkflowState.RELEASED)));
        assertTrue(ResultVisibilityPolicy.isVisible(resultIn(WorkflowState.AMENDED)));
    }

    @Test
    void unverifiedResultsAreNeverVisible() {
        assertFalse(ResultVisibilityPolicy.isVisible(resultIn(WorkflowState.QC_PENDING)));
        assertFalse(ResultVisibilityPolicy.isVisible(resultIn(WorkflowState.QC_FAILED)));
        assertFalse(ResultVisibilityPolicy.isVisible(resultIn(WorkflowState.PENDING_VERIFICATION)));
    }

    @Test
    void requireVisibleAcceptsAVisibleResult() {
        assertDoesNotThrow(() -> ResultVisibilityPolicy.requireVisible(resultIn(WorkflowState.RELEASED)));
    }

    @Test
    void requireVisibleRejectsPendingResultAsNotFound() {
        assertThrows(UnknownSpecimenOrOrderException.class,
                () -> ResultVisibilityPolicy.requireVisible(resultIn(WorkflowState.PENDING_VERIFICATION)));
    }

    @Test
    void requireVisibleRejectsNullAsNotFound() {
        assertThrows(UnknownSpecimenOrOrderException.class,
                () -> ResultVisibilityPolicy.requireVisible(null));
    }
}

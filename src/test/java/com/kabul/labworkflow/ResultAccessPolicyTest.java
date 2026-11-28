package com.kabul.labworkflow;

import com.kabul.labworkflow.domain.LabOrder;
import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.service.ResultAccessPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain unit tests (no Spring context) for the object-level access rules
 * (REQ-4.8.4 / REQ-4.8.5). They cover the IDOR/BOLA case: a patient or a
 * clinician must not read a result that belongs to someone else.
 */
class ResultAccessPolicyTest {

    private static final String OWNER_PATIENT = "patient1";
    private static final String OWNER_CLINICIAN = "clinician1";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static void loginAs(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        username, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private static Result resultIn(WorkflowState state) {
        LabOrder order = new LabOrder("ORD-TEST0001", "PT-0001", OWNER_CLINICIAN, null);
        order.setPatientUsername(OWNER_PATIENT);
        Specimen specimen = new Specimen("SPX-TEST000001", order);
        Result result = new Result(specimen, "ANALYZER-1", "95", "mg/dL");
        result.setState(state);
        return result;
    }

    @Test
    void owningPatientCanReadTheirReleasedResult() {
        loginAs(OWNER_PATIENT, "PATIENT");
        assertTrue(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.RELEASED)));
    }

    @Test
    void anotherPatientCannotReadTheResult() {
        loginAs("patient2", "PATIENT");
        assertFalse(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.RELEASED)));
    }

    @Test
    void owningClinicianCanReadTheResult() {
        loginAs(OWNER_CLINICIAN, "CLINICIAN");
        assertTrue(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.RELEASED)));
    }

    @Test
    void anotherClinicianCannotReadTheResult() {
        loginAs("clinician2", "CLINICIAN");
        assertFalse(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.RELEASED)));
    }

    @Test
    void laboratoryStaffCanReadAnyVisibleResult() {
        for (String role : List.of("LAB_TECHNICIAN", "VERIFIER", "ADMINISTRATOR", "SECURITY_AUDITOR")) {
            loginAs("someone", role);
            assertTrue(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.RELEASED)), role);
        }
    }

    @Test
    void nobodyCanReadAResultThatIsNotYetVisible() {
        loginAs("verifier1", "VERIFIER");
        assertFalse(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.PENDING_VERIFICATION)));
        loginAs(OWNER_PATIENT, "PATIENT");
        assertFalse(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.QC_FAILED)));
    }

    @Test
    void unauthenticatedCallerIsDenied() {
        SecurityContextHolder.clearContext();
        assertFalse(ResultAccessPolicy.isAccessible(resultIn(WorkflowState.RELEASED)));
    }

    @Test
    void deniedRequestLooksLikeNotFound() {
        loginAs("patient2", "PATIENT");
        assertThrows(UnknownSpecimenOrOrderException.class,
                () -> ResultAccessPolicy.requireAccessible(resultIn(WorkflowState.RELEASED)));
        assertThrows(UnknownSpecimenOrOrderException.class,
                () -> ResultAccessPolicy.requireAccessible(null));
    }

    @Test
    void allowedRequestDoesNotThrow() {
        loginAs(OWNER_PATIENT, "PATIENT");
        assertDoesNotThrow(() -> ResultAccessPolicy.requireAccessible(resultIn(WorkflowState.RELEASED)));
    }
}

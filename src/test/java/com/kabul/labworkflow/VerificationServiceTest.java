package com.kabul.labworkflow;

import com.kabul.labworkflow.domain.LabOrder;
import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.ResultVersionRepository;
import com.kabul.labworkflow.repository.SpecimenRepository;
import com.kabul.labworkflow.security.SignatureService;
import com.kabul.labworkflow.service.VerificationService;
import com.kabul.labworkflow.service.WorkflowStateMachine;
import com.kabul.labworkflow.websocket.WorkflowEventPublisher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Plain unit tests (Mockito, no Spring context) of: separation of duties between
 * verifying and releasing, rejection of a pending result by a verifier, and
 * re-queueing a QC-failed result for a new analysis.
 */
class VerificationServiceTest {

    private ResultRepository resultRepository;
    private SpecimenRepository specimenRepository;
    private VerificationService service;
    private Specimen specimen;
    private Result result;

    private static void loginAs(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @BeforeEach
    void setUp() {
        resultRepository = Mockito.mock(ResultRepository.class);
        specimenRepository = Mockito.mock(SpecimenRepository.class);
        service = new VerificationService(resultRepository, Mockito.mock(ResultVersionRepository.class),
                new WorkflowStateMachine(), Mockito.mock(SignatureService.class),
                Mockito.mock(WorkflowEventPublisher.class), specimenRepository);

        LabOrder order = new LabOrder("ORD-TEST0001", "PT-0001", "clinician1", null);
        specimen = new Specimen("SPX-TEST000001", order);
        result = new Result(specimen, "ANALYZER-1", "95", "mg/dL");
        result.setId(7L);
        Mockito.when(resultRepository.findById(7L)).thenReturn(Optional.of(result));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theVerifierCannotAlsoReleaseTheResult() {
        result.setState(WorkflowState.VERIFIED);
        result.setVerifiedByUsername("verifier1");
        loginAs("verifier1", "VERIFIER");

        assertThrows(IllegalStateException.class, () -> service.release(7L));
        assertEquals(WorkflowState.VERIFIED, result.getState());
    }

    @Test
    void aDifferentUserCanReleaseTheResult() {
        result.setState(WorkflowState.VERIFIED);
        result.setVerifiedByUsername("verifier1");
        loginAs("admin1", "ADMINISTRATOR");

        service.release(7L);
        assertEquals(WorkflowState.RELEASED, result.getState());
    }

    @Test
    void rejectSendsAPendingResultBackToQcFailedWithTheReason() {
        result.setState(WorkflowState.PENDING_VERIFICATION);
        loginAs("verifier1", "VERIFIER");

        service.reject(7L, "value looks implausible");
        assertEquals(WorkflowState.QC_FAILED, result.getState());
        assertEquals(true, result.getQcFailureReason().contains("value looks implausible"));
    }

    @Test
    void onlyAPendingResultCanBeRejected() {
        result.setState(WorkflowState.RELEASED);
        loginAs("verifier1", "VERIFIER");
        assertThrows(RuntimeException.class, () -> service.reject(7L, "no"));
    }

    @Test
    void requeueReturnsTheSpecimenToAnalysisAndRemovesTheFailedResult() {
        specimen.setState(WorkflowState.QC_PENDING);
        result.setState(WorkflowState.QC_FAILED);
        result.setQcFailureReason("out of range");
        loginAs("verifier1", "VERIFIER");

        VerificationService.RequeueOutcome outcome = service.requeue(7L);

        assertEquals(WorkflowState.IN_ANALYSIS, specimen.getState());
        assertEquals("95", outcome.previousValue());
        Mockito.verify(resultRepository).delete(result);
    }

    @Test
    void onlyAQcFailedResultCanBeRequeued() {
        result.setState(WorkflowState.PENDING_VERIFICATION);
        loginAs("verifier1", "VERIFIER");
        assertThrows(IllegalStateException.class, () -> service.requeue(7L));
        Mockito.verify(resultRepository, Mockito.never()).delete(Mockito.any(Result.class));
    }
}

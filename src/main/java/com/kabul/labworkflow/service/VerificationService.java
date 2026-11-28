package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.ResultVersion;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.NotVerifiedException;
import com.kabul.labworkflow.exception.QcNotPassedException;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.ResultVersionRepository;
import com.kabul.labworkflow.repository.SpecimenRepository;
import com.kabul.labworkflow.security.Auditable;
import com.kabul.labworkflow.security.SignatureService;
import com.kabul.labworkflow.websocket.WorkflowEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Result verification and release. Implements REQ-4.5.1 - REQ-4.5.4:
 * only a Verifier (or higher) may verify; release requires prior
 * verification; every transition is checked against the workflow state
 * machine so no stage can be skipped. Both actions are digitally signed
 * (RSA, {@link SignatureService}) for non-repudiation, and broadcast live
 * to connected dashboards over WebSocket.
 */
@Service
@RequiredArgsConstructor
public class VerificationService {

    private final ResultRepository resultRepository;
    private final ResultVersionRepository resultVersionRepository;
    private final WorkflowStateMachine stateMachine;
    private final SignatureService signatureService;
    private final WorkflowEventPublisher eventPublisher;
    private final SpecimenRepository specimenRepository;

    @PreAuthorize("hasAnyRole('VERIFIER', 'ADMINISTRATOR')")
    @Auditable(action = "VERIFY_RESULT", targetType = "Result")
    @Transactional
    public Result verify(Long resultId) {
        Result result = requireResult(resultId);
        if (result.getState() != WorkflowState.PENDING_VERIFICATION) {
            // Covers both "not yet QC-passed" and "already verified/released".
            throw new QcNotPassedException(
                    "Result " + resultId + " is not eligible for verification (state=" + result.getState() + ").");
        }
        stateMachine.validateTransition(result.getState(), WorkflowState.VERIFIED);

        Instant now = Instant.now();
        String actor = currentUser();
        String payload = SignatureService.canonicalPayload(
                "VERIFY", resultId, result.getCurrentValue(), actor, now.toString());

        result.setState(WorkflowState.VERIFIED);
        result.setVerifiedByUsername(actor);
        result.setVerifiedAt(now);
        result.setVerificationSignature(signatureService.sign(payload));
        resultRepository.save(result);

        // Version 1 of the correction history is always the originally
        // verified/released value (REQ-4.6.2).
        ResultVersion version = new ResultVersion(result, 1, result.getCurrentValue(),
                "Initial verified value", actor);
        version.setSignature(result.getVerificationSignature());
        resultVersionRepository.save(version);

        eventPublisher.resultEvent(result.getId(), result.getState().name(), result.getSpecimen().getBarcode());
        return result;
    }

    @PreAuthorize("hasAnyRole('VERIFIER', 'ADMINISTRATOR')")
    @Auditable(action = "RELEASE_RESULT", targetType = "Result")
    @Transactional
    public Result release(Long resultId) {
        Result result = requireResult(resultId);
        if (result.getState() != WorkflowState.VERIFIED) {
            // REQ-4.5.2: prevent release of any result not first verified.
            throw new NotVerifiedException(
                    "Result " + resultId + " cannot be released before verification (state=" + result.getState() + ").");
        }
        stateMachine.validateTransition(result.getState(), WorkflowState.RELEASED);

        String actor = currentUser();
        // Separation of duties: a second person must release what the first one verified.
        if (actor.equals(result.getVerifiedByUsername())) {
            throw new IllegalStateException(
                    "Separation of duties: the user who verified this result cannot also release it.");
        }

        Instant now = Instant.now();
        String payload = SignatureService.canonicalPayload(
                "RELEASE", resultId, result.getCurrentValue(), actor, now.toString());

        result.setState(WorkflowState.RELEASED);
        result.setReleasedAt(now);
        result.setReleaseSignature(signatureService.sign(payload));
        resultRepository.save(result);

        eventPublisher.resultEvent(result.getId(), result.getState().name(), result.getSpecimen().getBarcode());
        return result;
    }

    /**
     * A verifier rejects a result that is waiting for verification (for example because the
     * value looks implausible). The result goes back to QC_FAILED with the reason recorded,
     * and can then be re-queued for analysis with {@link #requeue}.
     */
    @PreAuthorize("hasAnyRole('VERIFIER', 'ADMINISTRATOR')")
    @Auditable(action = "REJECT_RESULT", targetType = "Result")
    @Transactional
    public Result reject(Long resultId, String reason) {
        Result result = requireResult(resultId);
        if (result.getState() != WorkflowState.PENDING_VERIFICATION) {
            throw new QcNotPassedException("Only a result that is pending verification can be rejected (state="
                    + result.getState() + ").");
        }
        stateMachine.validateTransition(result.getState(), WorkflowState.QC_FAILED);

        String text = "Rejected by verifier " + currentUser() + ": " + reason;
        result.setState(WorkflowState.QC_FAILED);
        result.setQcFailureReason(text.length() > 250 ? text.substring(0, 250) : text);
        resultRepository.save(result);

        eventPublisher.resultEvent(result.getId(), result.getState().name(), result.getSpecimen().getBarcode());
        return result;
    }

    /** What was thrown away by a re-queue; kept in the audit log as the record of the failed attempt. */
    public record RequeueOutcome(String specimenBarcode, String previousValue, String previousFailureReason) {}

    /**
     * Sends a QC-failed (or rejected) result back for a new analysis: the specimen returns to
     * IN_ANALYSIS through the state machine, and the failed result is removed so the analyzer can
     * submit a fresh one. The failed value and reason stay in the audit log.
     */
    @PreAuthorize("hasAnyRole('VERIFIER', 'ADMINISTRATOR')")
    @Auditable(action = "REQUEUE_RESULT", targetType = "Result")
    @Transactional
    public RequeueOutcome requeue(Long resultId) {
        Result result = requireResult(resultId);
        if (result.getState() != WorkflowState.QC_FAILED) {
            throw new IllegalStateException("Only a QC-failed result can be re-queued for analysis (state="
                    + result.getState() + ").");
        }
        Specimen specimen = result.getSpecimen();
        if (specimen.getState() == WorkflowState.QC_PENDING) {
            stateMachine.validateTransition(WorkflowState.QC_PENDING, WorkflowState.QC_FAILED);
            specimen.setState(WorkflowState.QC_FAILED);
        }
        stateMachine.validateTransition(specimen.getState(), WorkflowState.IN_ANALYSIS);
        specimen.setState(WorkflowState.IN_ANALYSIS);
        specimenRepository.save(specimen);

        RequeueOutcome outcome = new RequeueOutcome(specimen.getBarcode(), result.getCurrentValue(),
                result.getQcFailureReason());
        resultRepository.delete(result);

        eventPublisher.resultEvent(resultId, "REQUEUED", specimen.getBarcode());
        return outcome;
    }

    private String currentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private Result requireResult(Long resultId) {
        return resultRepository.findById(resultId)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown result id: " + resultId));
    }
}

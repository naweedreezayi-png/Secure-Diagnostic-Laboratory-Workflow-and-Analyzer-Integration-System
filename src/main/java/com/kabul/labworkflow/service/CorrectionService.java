package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.ResultVersion;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.ResultVersionRepository;
import com.kabul.labworkflow.security.Auditable;
import com.kabul.labworkflow.security.SignatureService;
import com.kabul.labworkflow.websocket.WorkflowEventPublisher;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Versioned correction of a released result. Implements REQ-4.6.1 -
 * REQ-4.6.3: a mandatory justification is required, every prior version is
 * preserved immutably, and the result is clearly marked "amended" to any
 * downstream GraphQL consumer. Corrections are digitally signed for
 * non-repudiation and broadcast live over WebSocket.
 */
@Service
@RequiredArgsConstructor
public class CorrectionService {

    private final ResultRepository resultRepository;
    private final ResultVersionRepository resultVersionRepository;
    private final WorkflowStateMachine stateMachine;
    private final SignatureService signatureService;
    private final WorkflowEventPublisher eventPublisher;

    @PreAuthorize("hasAnyRole('VERIFIER', 'ADMINISTRATOR')")
    @Auditable(action = "CORRECT_RESULT", targetType = "Result")
    @Transactional
    public Result correct(Long resultId, String newValue, @NotBlank String reason) {
        if (reason == null || reason.isBlank()) {
            // REQ-4.6.1: a mandatory reason is required for every correction.
            throw new IllegalArgumentException("A justification/reason is required to correct a released result.");
        }
        Result result = resultRepository.findById(resultId)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown result id: " + resultId));

        if (result.getState() != WorkflowState.RELEASED && result.getState() != WorkflowState.AMENDED) {
            throw new IllegalStateException(
                    "Only a released (or previously amended) result may be corrected; current state=" + result.getState());
        }

        stateMachine.validateTransition(WorkflowState.RELEASED, WorkflowState.AMENDED);

        Instant now = Instant.now();
        String actor = currentUser();
        String payload = SignatureService.canonicalPayload("CORRECT", resultId, newValue, actor, now.toString());
        String signature = signatureService.sign(payload);

        int nextVersion = resultVersionRepository.findByResultOrderByVersionNumberAsc(result).size() + 1;
        ResultVersion version = new ResultVersion(result, nextVersion, newValue, reason, actor);
        version.setSignature(signature);
        resultVersionRepository.save(version);

        result.setCurrentValue(newValue);
        result.setState(WorkflowState.AMENDED);
        result.setAmended(true);
        Result saved = resultRepository.save(result);

        eventPublisher.resultEvent(saved.getId(), saved.getState().name(), saved.getSpecimen().getBarcode());
        return saved;
    }

    /** REQ-4.6.2/4.6.3: full, immutable correction history, oldest first. */
    public List<ResultVersion> history(Long resultId) {
        Result result = resultRepository.findById(resultId)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown result id: " + resultId));
        // Same object-level rule as the PDF/FHIR/GraphQL reads: without it any
        // logged-in user (even a patient) could read another person's result
        // values and correction reasons just by guessing a result id (IDOR).
        ResultAccessPolicy.requireAccessible(result);
        return resultVersionRepository.findByResultOrderByVersionNumberAsc(result);
    }

    private String currentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}

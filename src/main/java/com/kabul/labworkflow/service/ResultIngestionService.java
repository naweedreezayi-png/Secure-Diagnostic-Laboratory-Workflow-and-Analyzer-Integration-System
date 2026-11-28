package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.SpecimenRepository;
import com.kabul.labworkflow.websocket.WorkflowEventPublisher;
import io.micrometer.tracing.Tracer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ingests a result submitted by a physical analyzer over gRPC
 * (REQ-4.3.2 - REQ-4.3.4). Invoked by
 * {@link com.kabul.labworkflow.grpc.AnalyzerGrpcServiceImpl}, never
 * directly by an external REST/GraphQL client.
 */
@Service
@RequiredArgsConstructor
public class ResultIngestionService {

    private final SpecimenRepository specimenRepository;
    private final ResultRepository resultRepository;
    private final WorkflowStateMachine stateMachine;
    private final QcService qcService;
    private final Tracer tracer;
    private final WorkflowEventPublisher eventPublisher;

    public record IngestOutcome(boolean accepted, String resultId, String qcStatus, String message) {}

    @Transactional
    public IngestOutcome ingest(String analyzerId, String specimenBarcode, String testCode,
                                 String resultValue, String unit) {
        Specimen specimen = specimenRepository.findByBarcode(specimenBarcode).orElse(null);
        if (specimen == null) {
            return new IngestOutcome(false, null, "N/A", "Unknown specimen barcode: " + specimenBarcode);
        }
        if (specimen.getState() == WorkflowState.RELEASED || specimen.getState() == WorkflowState.AMENDED) {
            // REQ-4.3.3: reject a result for an already-released specimen/order.
            return new IngestOutcome(false, null, "N/A",
                    "Specimen " + specimenBarcode + " is already released; result rejected.");
        }
        if (!specimen.getOrder().getTestDefinition().getTestCode().equals(testCode)) {
            return new IngestOutcome(false, null, "N/A",
                    "Test code " + testCode + " does not match ordered test for this specimen.");
        }

        // Advance the specimen state machine: InAnalysis -> QcPending.
        stateMachine.validateTransition(specimen.getState(), WorkflowState.QC_PENDING);
        specimen.setState(WorkflowState.QC_PENDING);
        specimenRepository.save(specimen);

        Result result = new Result(specimen, analyzerId, resultValue, unit);

        QcService.QcOutcome qcOutcome = qcService.evaluate(
                testCode, specimen.getOrder().getPatientReference(), safeParse(resultValue));

        if (qcOutcome.passed()) {
            stateMachine.validateTransition(result.getState(), WorkflowState.PENDING_VERIFICATION);
            result.setState(WorkflowState.PENDING_VERIFICATION);
        } else {
            stateMachine.validateTransition(result.getState(), WorkflowState.QC_FAILED);
            result.setState(WorkflowState.QC_FAILED);
            result.setQcFailureReason(qcOutcome.failureReason());
        }
        resultRepository.save(result);

        // REQ-4.3.4: correlate this ingestion with the current distributed trace.
        String traceId = tracer.currentSpan() != null
                ? tracer.currentSpan().context().traceId()
                : "n/a";

        eventPublisher.resultEvent(result.getId(), result.getState().name(), specimenBarcode);
        if (!qcOutcome.passed()) {
            eventPublisher.notification("WARNING", "QC_FAILURE",
                    "Result for " + specimenBarcode + " (" + testCode + ") failed QC: " + qcOutcome.failureReason(),
                    specimenBarcode);
        }

        return new IngestOutcome(true, String.valueOf(result.getId()),
                result.getState().name(), "Accepted (trace=" + traceId + ")");
    }

    private double safeParse(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    /** Used by {@link com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException} callers, if needed. */
    public Result requireResult(Long resultId) {
        return resultRepository.findById(resultId)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown result id: " + resultId));
    }
}

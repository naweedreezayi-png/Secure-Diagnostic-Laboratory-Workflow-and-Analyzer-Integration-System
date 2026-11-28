package com.kabul.labworkflow.service;

import com.kabul.labworkflow.security.Auditable;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

/**
 * Demo helper: lets a laboratory technician send a result "as if" an
 * analyzer had sent it, without needing a gRPC client such as grpcurl.
 * <p>
 * It does not bypass any rule: it calls the very same
 * {@link ResultIngestionService#ingest} the gRPC service uses (state machine,
 * QC rules, live events), under the fixed analyzer id {@value #SIMULATOR_ID}
 * so simulated results can always be told apart from real instrument results.
 * Every call is written to the audit log.
 * <p>
 * Switch it off (for example in a real deployment) with
 * {@code app.analyzer-simulator.enabled=false}
 * (environment variable {@code APP_ANALYZER_SIMULATOR_ENABLED=false}).
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.analyzer-simulator.enabled", havingValue = "true", matchIfMissing = true)
public class AnalyzerSimulatorService {

    public static final String SIMULATOR_ID = "SIMULATOR-1";

    private final ResultIngestionService resultIngestionService;
    private final WorkQueueService workQueueService;

    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN', 'ADMINISTRATOR')")
    @Auditable(action = "SIMULATE_ANALYZER_RESULT", targetType = "Specimen")
    public ResultIngestionService.IngestOutcome submit(String specimenBarcode, String testCode,
                                                       String resultValue, String unit) {
        workQueueService.claim(specimenBarcode, SIMULATOR_ID);
        return resultIngestionService.ingest(SIMULATOR_ID, specimenBarcode, testCode, resultValue,
                unit == null ? "" : unit);
    }
}

package com.kabul.labworkflow.web;

import com.kabul.labworkflow.service.AnalyzerSimulatorService;
import com.kabul.labworkflow.service.ResultIngestionService;
import com.kabul.labworkflow.web.dto.SimulatedResultRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST entry point of the analyzer simulator used by the dashboard's
 * "Analyzer simulator" card. Authorization (laboratory technician or
 * administrator) is enforced in {@link AnalyzerSimulatorService}, not here.
 */
@RestController
@RequestMapping("/api/v1/analyzer-simulator")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.analyzer-simulator.enabled", havingValue = "true", matchIfMissing = true)
public class AnalyzerSimulatorController {

    private final AnalyzerSimulatorService simulatorService;

    @PostMapping("/results")
    public ResultIngestionService.IngestOutcome submit(@Valid @RequestBody SimulatedResultRequest request) {
        return simulatorService.submit(request.specimenBarcode(), request.testCode(),
                request.resultValue(), request.unit());
    }
}

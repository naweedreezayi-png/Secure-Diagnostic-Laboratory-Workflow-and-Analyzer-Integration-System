package com.kabul.labworkflow.web;

import com.kabul.labworkflow.service.FhirExportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Exposes a simplified FHIR R4 {@code Observation} JSON for a result -
 * see {@link FhirExportService} for exactly what is and is not
 * spec-compliant here. Visibility and per-result ownership are both
 * enforced inside the service via
 * {@link com.kabul.labworkflow.service.ResultAccessPolicy} (see its
 * Javadoc for why a bare {@code resultId} path variable needs an
 * object-level check, not just an authentication check).
 */
@RestController
@RequestMapping("/api/v1/results")
@RequiredArgsConstructor
public class FhirController {

    private final FhirExportService fhirExportService;

    @GetMapping("/{resultId}/fhir")
    public Map<String, Object> observation(@PathVariable Long resultId) {
        return fhirExportService.toObservation(resultId);
    }
}

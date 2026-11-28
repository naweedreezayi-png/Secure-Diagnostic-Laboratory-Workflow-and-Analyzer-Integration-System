package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Produces a simplified FHIR R4 {@code Observation} resource for a
 * released result, as a minimal, educational starting point for real
 * hospital-information-system (HL7/FHIR) integration - explicitly NOT a
 * full, spec-compliant FHIR server (no capability statement, no
 * `_search`/paging semantics, no terminology validation, no
 * Patient/ServiceRequest resources of its own). A production integration
 * would use a proper FHIR library (e.g. HAPI FHIR) instead of building
 * this JSON by hand. See README "Requirement coverage" for what this
 * does and does not cover.
 */
@Service
@RequiredArgsConstructor
public class FhirExportService {

    private final ResultRepository resultRepository;

    public Map<String, Object> toObservation(Long resultId) {
        Result result = resultRepository.findById(resultId)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown result id: " + resultId));
        // REQ-4.8.2, enforced consistently across every read surface: a
        // pending/QC-failed result may never be exported, FHIR included.
        ResultAccessPolicy.requireAccessible(result);

        Map<String, Object> observation = new LinkedHashMap<>();
        observation.put("resourceType", "Observation");
        observation.put("id", "result-" + result.getId());
        observation.put("status", mapStatus(result.getState().name()));

        Map<String, Object> code = new LinkedHashMap<>();
        code.put("text", result.getSpecimen().getOrder().getTestDefinition().getTestName());
        Map<String, Object> coding = new LinkedHashMap<>();
        coding.put("system", "http://example.org/lab-test-codes"); // local code system for the course demo
        coding.put("code", result.getSpecimen().getOrder().getTestDefinition().getTestCode());
        coding.put("display", result.getSpecimen().getOrder().getTestDefinition().getTestName());
        code.put("coding", java.util.List.of(coding));
        observation.put("code", code);

        Map<String, Object> subject = new LinkedHashMap<>();
        // Synthetic patient reference only (SRS 2.7: no real patient data used).
        subject.put("reference", "Patient/" + result.getSpecimen().getOrder().getPatientReference());
        observation.put("subject", subject);

        Map<String, Object> specimen = new LinkedHashMap<>();
        specimen.put("reference", "Specimen/" + result.getSpecimen().getBarcode());
        observation.put("specimen", specimen);

        if (result.getReleasedAt() != null) {
            observation.put("effectiveDateTime", DateTimeFormatter.ISO_INSTANT.format(result.getReleasedAt()));
        }
        observation.put("issued", DateTimeFormatter.ISO_INSTANT.format(result.getCreatedAt()));

        Map<String, Object> valueQuantity = new LinkedHashMap<>();
        valueQuantity.put("value", parseNumericOrNull(result.getCurrentValue()));
        valueQuantity.put("unit", result.getUnit());
        observation.put("valueQuantity", valueQuantity);

        if (result.isAmended()) {
            observation.put("extension", java.util.List.of(Map.of(
                    "url", "http://example.org/fhir/StructureDefinition/amended-result",
                    "valueBoolean", true)));
        }

        return observation;
    }

    private String mapStatus(String internalState) {
        return switch (internalState) {
            case "RELEASED" -> "final";
            case "AMENDED" -> "corrected";
            case "VERIFIED" -> "preliminary";
            default -> "unknown";
        };
    }

    private Object parseNumericOrNull(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return value; // non-numeric result value - pass through as text
        }
    }
}

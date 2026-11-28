package com.kabul.labworkflow.web.dto;

import com.kabul.labworkflow.domain.Result;

import java.time.Instant;

/** Flat, read-only view of a visible result for the clinician's page (no signatures, no internals). */
public record ClinicianResultView(Long id, String orderNumber, String patientReference, String specimenBarcode,
                                  String testCode, String testName, String value, String unit, String state,
                                  Instant releasedAt) {

    public static ClinicianResultView of(Result r) {
        var order = r.getSpecimen().getOrder();
        return new ClinicianResultView(r.getId(), order.getOrderNumber(), order.getPatientReference(),
                r.getSpecimen().getBarcode(), order.getTestDefinition().getTestCode(),
                order.getTestDefinition().getTestName(), r.getCurrentValue(), r.getUnit(),
                r.getState().name(), r.getReleasedAt());
    }
}

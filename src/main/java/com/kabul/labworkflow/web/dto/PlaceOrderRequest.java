package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Identifier-style fields are restricted to a safe character set, so
 * markup, quotes and control characters can never be stored in the first
 * place (defense in depth on top of output escaping and parameterized
 * queries - mitigates stored XSS and injection payloads).
 */
public record PlaceOrderRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[\\p{L}\\p{N} ._\\-]+$",
                message = "patientReference contains illegal characters") String patientReference,
        /** Optional and ignored for clinicians: the server uses the authenticated username. */
        @Size(max = 64) @Pattern(regexp = "^[\\p{L}\\p{N} ._\\-]*$",
                message = "orderingClinician contains illegal characters") String orderingClinician,
        @NotBlank @Size(max = 32) @Pattern(regexp = "^[A-Za-z0-9_\\-]+$",
                message = "testCode contains illegal characters") String testCode,
        /** Optional: links this order to a PATIENT-role account's portal view. */
        @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_.\\-]*$",
                message = "patientUsername contains illegal characters") String patientUsername) {
}

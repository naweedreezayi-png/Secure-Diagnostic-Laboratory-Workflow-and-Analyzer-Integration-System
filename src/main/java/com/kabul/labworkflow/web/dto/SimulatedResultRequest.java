package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Body of the analyzer-simulator call. The field rules are the same as the
 * ones {@code AnalyzerGrpcServiceImpl} applies to a real analyzer message,
 * so a simulated result can never be something a real analyzer could not send.
 */
public record SimulatedResultRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9\\-]{1,32}$",
                message = "specimenBarcode contains illegal characters") String specimenBarcode,
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9_\\-]{1,32}$",
                message = "testCode contains illegal characters") String testCode,
        @NotBlank @Pattern(regexp = "^-?\\d{1,10}(\\.\\d{1,4})?$",
                message = "resultValue must be a plain number") String resultValue,
        @Pattern(regexp = "^[A-Za-z0-9/%.^ \\-]{0,16}$",
                message = "unit contains illegal characters") String unit) {
}

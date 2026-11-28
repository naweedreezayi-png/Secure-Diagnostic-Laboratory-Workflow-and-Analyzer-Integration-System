package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateTestRequest(
        @NotBlank @Size(max = 32) @Pattern(regexp = "^[A-Za-z0-9_\\-]+$") String testCode,
        @NotBlank @Size(max = 100) @Pattern(regexp = "^[\\p{L}\\p{N} ._\\-()/]+$") String testName,
        @NotBlank @Size(max = 32) @Pattern(regexp = "^[A-Za-z0-9_\\- ]+$") String specimenType,
        @Size(max = 16) String referenceRangeLow,
        @Size(max = 16) String referenceRangeHigh,
        @Size(max = 16) String unit,
        @Min(1) @Max(100000) int turnaroundTargetMinutes) {
}

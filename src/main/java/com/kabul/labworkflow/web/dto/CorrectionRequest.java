package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CorrectionRequest(
        @NotBlank @Size(max = 32) @Pattern(regexp = "^[0-9A-Za-z.,+\\-<>/ ]+$",
                message = "newValue contains illegal characters") String newValue,
        @NotBlank @Size(max = 500) String reason) {
}

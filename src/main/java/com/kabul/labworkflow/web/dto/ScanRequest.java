package com.kabul.labworkflow.web.dto;

import com.kabul.labworkflow.domain.WorkflowState;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ScanRequest(
        @NotNull WorkflowState targetStage,
        @Size(max = 64) @Pattern(regexp = "^[\\p{L}\\p{N} ._\\-]*$",
                message = "location contains illegal characters") String location) {
}

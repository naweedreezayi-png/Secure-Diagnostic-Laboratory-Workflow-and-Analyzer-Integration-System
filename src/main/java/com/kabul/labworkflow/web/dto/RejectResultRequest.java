package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectResultRequest(@NotBlank @Size(max = 150) String reason) {
}

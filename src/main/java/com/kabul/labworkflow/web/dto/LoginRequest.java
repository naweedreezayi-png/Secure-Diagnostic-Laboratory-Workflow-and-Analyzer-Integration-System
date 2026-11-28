package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Size(max = 64) String username,
        // BCrypt only uses the first 72 bytes; capping length also stops
        // oversized-password abuse before any hashing work happens.
        @NotBlank @Size(max = 128) String password) {
}

package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Patient self-registration. There is deliberately no role field: the server
 * always creates a PATIENT account, so a caller can never register as staff.
 */
public record RegisterRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9_.\\-]{3,32}$",
                message = "username must be 3-32 letters, digits, '_', '.' or '-'") String username,
        @NotBlank @Size(min = 12, max = 128, message = "password must be 12-128 characters") String password) {
}

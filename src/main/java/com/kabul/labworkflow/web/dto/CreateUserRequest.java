package com.kabul.labworkflow.web.dto;

import com.kabul.labworkflow.domain.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Administrator creates an account of any role. */
public record CreateUserRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9_.\\-]{3,32}$",
                message = "username must be 3-32 letters, digits, '_', '.' or '-'") String username,
        @NotBlank @Size(min = 12, max = 128, message = "password must be 12-128 characters") String password,
        @NotNull Role role) {
}

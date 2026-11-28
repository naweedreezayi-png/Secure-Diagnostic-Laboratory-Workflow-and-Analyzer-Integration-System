package com.kabul.labworkflow.web.dto;

import com.kabul.labworkflow.domain.Role;
import jakarta.validation.constraints.Size;

/** Administrator changes an account. Every field is optional; only the ones sent are changed. */
public record UpdateUserRequest(
        Role role,
        Boolean enabled,
        @Size(min = 12, max = 128, message = "password must be 12-128 characters") String password) {
}

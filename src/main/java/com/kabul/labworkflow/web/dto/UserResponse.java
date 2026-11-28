package com.kabul.labworkflow.web.dto;

import com.kabul.labworkflow.domain.Role;
import com.kabul.labworkflow.domain.User;

/** What the API returns about a user. Deliberately has no password hash. */
public record UserResponse(Long id, String username, Role role, boolean enabled) {

    public static UserResponse of(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getRole(), user.isEnabled());
    }
}

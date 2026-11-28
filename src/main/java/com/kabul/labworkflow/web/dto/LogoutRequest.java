package com.kabul.labworkflow.web.dto;

import jakarta.validation.constraints.Size;

/** Optional body for logout: the refresh token to revoke along with the access token. */
public record LogoutRequest(@Size(max = 2048) String refreshToken) {
}

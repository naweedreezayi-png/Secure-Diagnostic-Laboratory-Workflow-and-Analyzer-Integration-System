package com.kabul.labworkflow.web.dto;

public record LoginResponse(String accessToken, String refreshToken, String tokenType, String role) {
    public LoginResponse(String accessToken, String refreshToken, String role) {
        this(accessToken, refreshToken, "Bearer", role);
    }
}

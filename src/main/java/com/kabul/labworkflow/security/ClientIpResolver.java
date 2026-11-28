package com.kabul.labworkflow.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Determines the client address used for rate limiting.
 * <p>
 * The {@code X-Forwarded-For} header is attacker-controlled unless the
 * application sits behind a reverse proxy that overwrites it. Trusting it
 * blindly lets an attacker send a different fake address with every
 * request and completely bypass IP-based rate limits (and also bloat the
 * limiter's memory). So it is IGNORED by default and the real TCP peer
 * address is used; set {@code app.trust-forwarded-headers=true} only when
 * a trusted proxy in front of the app rewrites that header.
 */
@Component
public class ClientIpResolver {

    private final boolean trustForwardedHeaders;

    public ClientIpResolver(@Value("${app.trust-forwarded-headers:false}") boolean trustForwardedHeaders) {
        this.trustForwardedHeaders = trustForwardedHeaders;
    }

    public String resolve(HttpServletRequest request) {
        if (trustForwardedHeaders) {
            String forwardedFor = request.getHeader("X-Forwarded-For");
            if (forwardedFor != null && !forwardedFor.isBlank()) {
                return forwardedFor.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}

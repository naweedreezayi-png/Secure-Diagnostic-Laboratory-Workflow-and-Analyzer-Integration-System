package com.kabul.labworkflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-client request-rate limit for every API call ({@code /api/**},
 * {@code /graphql} and the WebSocket endpoint {@code /ws/**}), so a single client flooding the server - scraping,
 * enumerating ids, or trying to exhaust threads/CPU (denial of service) -
 * is answered cheaply with HTTP 429 instead of degrading the service for
 * everyone else. It runs BEFORE JWT parsing and any database access (see
 * {@link SecurityConfig}), which is what keeps a flood inexpensive.
 * <p>
 * Fixed one-minute window per client address. Static frontend files are
 * not limited. Memory is bounded: expired windows are purged and the map
 * is reset if it still grows beyond {@link #MAX_TRACKED_CLIENTS}.
 * The client address comes from {@link ClientIpResolver}, which ignores the
 * spoofable {@code X-Forwarded-For} header unless explicitly trusted.
 */
@Component
@RequiredArgsConstructor
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_TRACKED_CLIENTS = 50_000;
    private static final long WINDOW_SECONDS = 60;

    private record Window(int count, Instant start) {
    }

    private final ClientIpResolver clientIpResolver;

    @Value("${app.api-rate-limit.requests-per-minute:300}")
    private int requestsPerMinute;

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.startsWith("/api/") || path.equals("/graphql") || path.startsWith("/ws"));
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                     @NonNull HttpServletResponse response,
                                     @NonNull FilterChain filterChain) throws ServletException, IOException {
        String client = clientIpResolver.resolve(request);
        if (tooManyRequests(client)) {
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(WINDOW_SECONDS));
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"message\":\"Too many requests. Please slow down.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean tooManyRequests(String client) {
        if (windows.size() > MAX_TRACKED_CLIENTS) {
            Instant cutoff = Instant.now().minusSeconds(WINDOW_SECONDS);
            windows.entrySet().removeIf(e -> e.getValue().start().isBefore(cutoff));
            if (windows.size() > MAX_TRACKED_CLIENTS) {
                windows.clear(); // hard cap on memory under a flood of unique addresses
            }
        }
        Window updated = windows.compute(client, (k, current) -> {
            Instant now = Instant.now();
            if (current == null || now.isAfter(current.start().plusSeconds(WINDOW_SECONDS))) {
                return new Window(1, now);
            }
            return new Window(current.count() + 1, current.start());
        });
        return updated.count() > requestsPerMinute;
    }
}

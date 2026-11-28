package com.kabul.labworkflow.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Reads the {@code Authorization: Bearer <token>} header on every request,
 * validates it, and - only for a valid ACCESS token - populates the
 * Spring Security context so downstream {@code @PreAuthorize} checks work
 * exactly as they did with HTTP Basic (REQ-4.8.1, REQ-4.7.1).
 * A missing/invalid token simply leaves the context empty; the request is
 * then rejected later by the security filter chain for any endpoint that
 * requires authentication.
 * <p>
 * As a fallback, an {@code ?access_token=} query parameter is also
 * accepted - solely so a plain {@code <a href>} browser download link
 * (e.g. the PDF report / FHIR export in the dashboard) can authenticate
 * without JavaScript setting a custom header. This is a deliberate,
 * narrow trade-off: query parameters can end up in server access logs or
 * browser history, so treat it as acceptable only for short-lived access
 * tokens in a course demo, and prefer the header form everywhere else.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";
    private static final String QUERY_PARAM = "access_token";

    private final JwtService jwtService;
    private final TokenRevocationService revocationService;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                     @NonNull HttpServletResponse response,
                                     @NonNull FilterChain filterChain) throws ServletException, IOException {
        String token = extractToken(request);
        if (token != null) {
            Optional<Claims> claims = jwtService.parse(token);
            if (claims.isPresent() && jwtService.isAccessToken(claims.get())
                    && !revocationService.isRevoked(claims.get())) {
                String username = claims.get().getSubject();
                var authorities = jwtService.authoritiesOf(claims.get());
                var authentication = new UsernamePasswordAuthenticationToken(username, null, authorities);
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        filterChain.doFilter(request, response);
    }

    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (header != null && header.startsWith(PREFIX)) {
            return header.substring(PREFIX.length());
        }
        String queryToken = request.getParameter(QUERY_PARAM);
        return (queryToken != null && !queryToken.isBlank()) ? queryToken : null;
    }
}

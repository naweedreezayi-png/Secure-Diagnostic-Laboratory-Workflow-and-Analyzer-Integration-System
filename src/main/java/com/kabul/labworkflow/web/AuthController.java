package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.User;
import com.kabul.labworkflow.repository.UserRepository;
import com.kabul.labworkflow.security.ClientIpResolver;
import com.kabul.labworkflow.security.JwtService;
import com.kabul.labworkflow.security.LoginRateLimiter;
import com.kabul.labworkflow.security.TokenRevocationService;
import com.kabul.labworkflow.service.AuditService;
import com.kabul.labworkflow.web.dto.LoginRequest;
import com.kabul.labworkflow.web.dto.LoginResponse;
import com.kabul.labworkflow.web.dto.LogoutRequest;
import com.kabul.labworkflow.web.dto.RefreshRequest;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Login, token refresh and logout.
 * <ul>
 *   <li>Login attempts are locked out after repeated failures
 *       ({@link LoginRateLimiter}); unknown-user and wrong-password take the
 *       same time and give the same message (no username enumeration).</li>
 *   <li>Every login success, failure and block is written to the application
 *       log, and failures/successes also to the audit log (OWASP 2025 A09:
 *       an attack must leave evidence). Usernames are sanitized first so an
 *       attacker cannot inject fake log lines through the username field.</li>
 *   <li>Refresh tokens are single-use (rotation). Presenting a refresh token
 *       that was already used means it was copied, so ALL of that user's
 *       tokens are revoked.</li>
 *   <li>Logout revokes the tokens server-side, so a stolen copy stops working.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final TokenRevocationService revocationService;
    private final AuditService auditService;

    /**
     * A valid BCrypt hash of a random value nobody knows. When the supplied
     * username does not exist we still run a full BCrypt comparison against
     * this, so "unknown user" and "wrong password" take the same amount of
     * time (otherwise response timing reveals which usernames exist).
     */
    private static final String DUMMY_HASH =
            new BCryptPasswordEncoder().encode(UUID.randomUUID().toString());

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        String safeName = safe(request.username());

        if (rateLimiter.isBlocked(clientIp, request.username())) {
            // Not written to the database (a flood of blocked attempts must not
            // become a write flood); the log line is the evidence.
            log.warn("SECURITY login blocked (lockout active): user='{}' ip={}", safeName, clientIp);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header("Retry-After", String.valueOf(rateLimiter.lockSeconds()))
                    .body(errorBody("Too many failed login attempts. Please try again later."));
        }

        Optional<User> user = userRepository.findByUsername(request.username());
        // Always perform exactly one BCrypt comparison (constant-time-ish path).
        String hashToCheck = user.map(User::getPasswordHash).orElse(DUMMY_HASH);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);
        boolean credentialsValid = user.isPresent() && user.get().isEnabled() && passwordMatches;

        if (!credentialsValid) {
            rateLimiter.recordFailure(clientIp, request.username());
            log.warn("SECURITY login failed: user='{}' ip={}", safeName, clientIp);
            audit(safeName, "LOGIN_FAILED", clientIp, false, "Invalid credentials");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorBody("Invalid username or password."));
        }

        rateLimiter.recordSuccess(clientIp, request.username());
        User u = user.get();
        audit(u.getUsername(), "LOGIN_SUCCESS", clientIp, true, "role=" + u.getRole().name());
        String accessToken = jwtService.generateAccessToken(u.getUsername(), u.getRole().name());
        String refreshToken = jwtService.generateRefreshToken(u.getUsername());
        return ResponseEntity.ok(new LoginResponse(accessToken, refreshToken, u.getRole().name()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest httpRequest) {
        Optional<Claims> parsed = jwtService.parse(request.refreshToken());
        if (parsed.isEmpty() || !jwtService.isRefreshToken(parsed.get())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorBody("Invalid or expired refresh token."));
        }
        Claims claims = parsed.get();
        String username = claims.getSubject();
        String clientIp = clientIpResolver.resolve(httpRequest);

        if (revocationService.isTokenRevoked(claims)) {
            // A refresh token is single-use. Seeing one a second time means a copy
            // exists somewhere it should not: end every session of that user.
            revocationService.revokeAllFor(username);
            log.warn("SECURITY refresh-token reuse detected for user='{}' ip={} - all sessions revoked",
                    safe(username), clientIp);
            audit(safe(username), "REFRESH_TOKEN_REUSE", clientIp, false, "All sessions revoked");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorBody("Invalid or expired refresh token."));
        }
        if (revocationService.isRevoked(claims)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorBody("Invalid or expired refresh token."));
        }

        Optional<User> user = userRepository.findByUsername(username);
        if (user.isEmpty() || !user.get().isEnabled()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorBody("Account no longer available."));
        }

        revocationService.revoke(claims); // rotation: this refresh token now works exactly once
        // The role is re-read from the database (not trusted from the old token).
        String accessToken = jwtService.generateAccessToken(username, user.get().getRole().name());
        String newRefreshToken = jwtService.generateRefreshToken(username);
        return ResponseEntity.ok(new LoginResponse(accessToken, newRefreshToken, user.get().getRole().name()));
    }

    /** Requires a valid access token (see SecurityConfig). Revokes it and, if supplied, the refresh token. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest,
                                       @Valid @RequestBody(required = false) LogoutRequest body) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication != null ? authentication.getName() : "unknown";

        String header = httpRequest.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            jwtService.parse(header.substring(7)).ifPresent(revocationService::revoke);
        }
        if (body != null && body.refreshToken() != null && !body.refreshToken().isBlank()) {
            jwtService.parse(body.refreshToken())
                    .filter(jwtService::isRefreshToken)
                    .filter(c -> username.equals(c.getSubject())) // only your own refresh token
                    .ifPresent(revocationService::revoke);
        }
        audit(safe(username), "LOGOUT", clientIpResolver.resolve(httpRequest), true, "Tokens revoked");
        return ResponseEntity.noContent().build();
    }

    /** Best-effort audit write: a failure to record must never break the login flow. */
    private void audit(String actor, String action, String clientIp, boolean allowed, String detail) {
        try {
            auditService.record(actor, action, "Auth", clientIp, allowed, null, detail, "n/a");
        } catch (RuntimeException e) {
            log.error("Could not write audit entry {}", action, e);
        }
    }

    /**
     * Makes a client-supplied name safe to put in a log line or audit row:
     * only plain characters survive, so newlines/control characters cannot be
     * used to forge extra log entries ("log injection"), and length is capped.
     */
    static String safe(String raw) {
        if (raw == null) {
            return "unknown";
        }
        String cleaned = raw.replaceAll("[^A-Za-z0-9_.@\\-]", "?");
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    private Map<String, String> errorBody(String message) {
        return Map.of("error", message);
    }
}

package com.kabul.labworkflow.security;

import io.jsonwebtoken.Claims;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side token revocation, which plain stateless JWTs lack.
 * <p>
 * Without it a stolen token stays valid until it expires (30 minutes for an
 * access token, 7 days for a refresh token) even after the real user logs
 * out. This service provides:
 * <ul>
 *   <li><b>Per-token revocation</b> (by {@code jti}): used by logout and by
 *       refresh-token rotation - each refresh token works exactly once.</li>
 *   <li><b>Revoke-everything-for-a-user</b>: if a refresh token that was
 *       already used is presented again, someone has copied it, so every
 *       token issued to that user before now is invalidated.</li>
 * </ul>
 * State is in memory, which matches the single-instance deployment of this
 * project (and since a random signing key is generated per run unless
 * {@code JWT_SECRET} is set, restarts invalidate tokens anyway). A
 * multi-instance deployment should keep this in Redis. Entries are removed
 * once the token would have expired anyway, so memory stays bounded.
 */
@Service
public class TokenRevocationService {

    /** jti -> moment the (revoked) token would have expired on its own. */
    private final Map<String, Instant> revokedTokens = new ConcurrentHashMap<>();

    /** username -> every token issued before this instant is invalid. */
    private final Map<String, Instant> revokedBefore = new ConcurrentHashMap<>();

    public void revoke(Claims claims) {
        if (claims == null || claims.getId() == null) {
            return;
        }
        Instant expiry = claims.getExpiration() != null ? claims.getExpiration().toInstant() : Instant.now().plus(8, ChronoUnit.DAYS);
        revokedTokens.put(claims.getId(), expiry);
    }

    /** True if this exact token (by id) was revoked - i.e. it is being reused. */
    public boolean isTokenRevoked(Claims claims) {
        return claims.getId() != null && revokedTokens.containsKey(claims.getId());
    }

    /** Invalidate every token already issued to {@code username}. */
    public void revokeAllFor(String username) {
        // JWT issue times have one-second resolution; truncating keeps a token
        // issued right AFTER this call (same second) valid.
        revokedBefore.put(username, Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    /** True if the token must be rejected for any revocation reason. */
    public boolean isRevoked(Claims claims) {
        if (isTokenRevoked(claims)) {
            return true;
        }
        Instant cutoff = revokedBefore.get(claims.getSubject());
        return cutoff != null && claims.getIssuedAt() != null && claims.getIssuedAt().toInstant().isBefore(cutoff);
    }

    @Scheduled(fixedDelay = 300_000)
    public void purgeExpired() {
        Instant now = Instant.now();
        revokedTokens.entrySet().removeIf(e -> e.getValue().isBefore(now));
    }
}

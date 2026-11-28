package com.kabul.labworkflow.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brute-force protection for the login endpoint (OWASP 2025 A07
 * "Authentication Failures").
 * <p>
 * Two independent limits, each of which LOCKS OUT (not merely slows down)
 * when exceeded:
 * <ol>
 *   <li><b>Per (client IP, username)</b>: {@code maxAttempts} failures within
 *       the window locks that pair for {@code lockSeconds}.</li>
 *   <li><b>Per username across ALL IPs</b>: {@code maxAttempts * 4} failures
 *       within the window locks the account for {@code lockSeconds}. This is
 *       what stops a distributed attack (many IPs, one target) that the first
 *       limit cannot see.</li>
 * </ol>
 * With the defaults (5 failures / 60 s, 5 minute lock) one machine gets at
 * most about 5 guesses per 5 minutes per account - roughly 60 per hour -
 * instead of the 5 per minute a plain sliding window would allow forever.
 * <p>
 * Trade-off, stated honestly: the per-username lock lets an attacker who
 * sends many bad logins keep a legitimate user locked out ("lockout DoS").
 * The lock is kept short (5 minutes) for that reason.
 * <p>
 * Memory is bounded: expired entries are purged and the maps are reset if
 * they still exceed {@link #MAX_TRACKED_KEYS}. Counters are in memory, which
 * suits a single instance; multiple instances should share them via Redis.
 */
@Component
public class LoginRateLimiter {

    private static final int MAX_TRACKED_KEYS = 20_000;
    private static final int GLOBAL_USERNAME_MULTIPLIER = 4;

    private final int maxAttempts;
    private final long windowSeconds;
    private final long lockSeconds;
    private final Map<String, State> attempts = new ConcurrentHashMap<>();

    public LoginRateLimiter(@Value("${app.login-rate-limit.max-attempts:5}") int maxAttempts,
                             @Value("${app.login-rate-limit.window-seconds:60}") long windowSeconds,
                             @Value("${app.login-rate-limit.lock-seconds:300}") long lockSeconds) {
        this.maxAttempts = maxAttempts;
        this.windowSeconds = windowSeconds;
        this.lockSeconds = lockSeconds;
    }

    private record State(int count, Instant windowStart, Instant blockedUntil) {
    }

    public long lockSeconds() {
        return lockSeconds;
    }

    public boolean isBlocked(String clientIp, String username) {
        Instant now = Instant.now();
        return blocked(ipKey(clientIp, username), now) || blocked(userKey(username), now);
    }

    public void recordFailure(String clientIp, String username) {
        purgeIfTooLarge();
        increment(ipKey(clientIp, username), maxAttempts);
        increment(userKey(username), maxAttempts * GLOBAL_USERNAME_MULTIPLIER);
    }

    public void recordSuccess(String clientIp, String username) {
        attempts.remove(ipKey(clientIp, username));
    }

    private boolean blocked(String key, Instant now) {
        State state = attempts.get(key);
        return state != null && state.blockedUntil() != null && now.isBefore(state.blockedUntil());
    }

    private void increment(String key, int limit) {
        attempts.compute(key, (k, current) -> {
            Instant now = Instant.now();
            if (current != null && current.blockedUntil() != null && now.isBefore(current.blockedUntil())) {
                return current; // already locked; do not extend the lock
            }
            State next;
            if (current == null || now.isAfter(current.windowStart().plusSeconds(windowSeconds))) {
                next = new State(1, now, null);
            } else {
                next = new State(current.count() + 1, current.windowStart(), null);
            }
            if (next.count() >= limit) {
                next = new State(next.count(), next.windowStart(), now.plusSeconds(lockSeconds));
            }
            return next;
        });
    }

    private void purgeIfTooLarge() {
        if (attempts.size() <= MAX_TRACKED_KEYS) {
            return;
        }
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(Math.max(windowSeconds, lockSeconds));
        attempts.entrySet().removeIf(e -> {
            State s = e.getValue();
            boolean locked = s.blockedUntil() != null && now.isBefore(s.blockedUntil());
            return !locked && s.windowStart().isBefore(cutoff);
        });
        if (attempts.size() > MAX_TRACKED_KEYS) {
            attempts.clear(); // hard cap on memory under a flood of unique keys
        }
    }

    private String ipKey(String clientIp, String username) {
        return "ip:" + clientIp + "|" + normalize(username);
    }

    private String userKey(String username) {
        return "user:" + normalize(username);
    }

    private String normalize(String username) {
        String u = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        return u.length() > 64 ? u.substring(0, 64) : u; // bound key size
    }
}

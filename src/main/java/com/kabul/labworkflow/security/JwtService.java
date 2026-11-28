package com.kabul.labworkflow.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and validates the JWTs used for authentication.
 * <p>
 * Access tokens are short-lived (default 30 min); refresh tokens are
 * longer-lived (default 7 days) and carry {@code type=refresh} so an access
 * endpoint can never be called with a refresh token or vice versa. Every
 * token has a unique id ({@code jti}) so it can be revoked individually
 * (logout, refresh-token rotation) via {@link TokenRevocationService}.
 * <p>
 * <b>Signing key.</b> There is deliberately NO default secret in the source
 * or configuration: a default that ships inside the project zip is public
 * knowledge, and anyone who knows it can mint a valid ADMINISTRATOR token.
 * If {@code JWT_SECRET} is not set, a fresh random 512-bit key is generated
 * for this run (sessions then end when the app restarts - acceptable for a
 * demo, and the safe failure mode). Set {@code JWT_SECRET} (32+ characters,
 * random) to keep sessions across restarts. The old public placeholder is
 * rejected outright.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    /** The default secret that earlier versions of this project shipped with - now refused. */
    private static final String LEGACY_PUBLIC_PLACEHOLDER =
            "change-this-development-only-secret-key-please-32bytes-min";

    private final SecretKey key;
    private final long accessTokenMinutes;
    private final long refreshTokenDays;

    public JwtService(@Value("${app.jwt.secret:}") String secret,
                       @Value("${app.jwt.access-token-minutes:30}") long accessTokenMinutes,
                       @Value("${app.jwt.refresh-token-days:7}") long refreshTokenDays) {
        byte[] bytes;
        if (secret == null || secret.isBlank()) {
            bytes = new byte[64];
            new SecureRandom().nextBytes(bytes);
            log.warn("JWT_SECRET is not set: generated a random signing key for this run. "
                    + "All logins end when the application restarts. "
                    + "Set the JWT_SECRET environment variable (32+ random characters) to keep sessions across restarts.");
        } else {
            if (LEGACY_PUBLIC_PLACEHOLDER.equals(secret.trim())) {
                throw new IllegalStateException(
                        "JWT_SECRET is set to the publicly known placeholder value. Remove it (a random key "
                                + "is then generated automatically) or set your own random secret.");
            }
            bytes = secret.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                throw new IllegalStateException(
                        "JWT_SECRET must be at least 32 bytes (characters) long; got " + bytes.length + ".");
            }
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.accessTokenMinutes = accessTokenMinutes;
        this.refreshTokenDays = refreshTokenDays;
    }

    public String generateAccessToken(String username, String role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(username)
                .claim("role", role)
                .claim("type", "access")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(accessTokenMinutes * 60)))
                .signWith(key)
                .compact();
    }

    public String generateRefreshToken(String username) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(username)
                .claim("type", "refresh")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(refreshTokenDays * 24 * 60 * 60)))
                .signWith(key)
                .compact();
    }

    /** Returns the parsed claims if the token is valid (signature + not expired), else empty. */
    public Optional<Claims> parse(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Optional.of(claims);
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public boolean isAccessToken(Claims claims) {
        return "access".equals(claims.get("type", String.class));
    }

    public boolean isRefreshToken(Claims claims) {
        return "refresh".equals(claims.get("type", String.class));
    }

    public Collection<? extends GrantedAuthority> authoritiesOf(Claims claims) {
        String role = claims.get("role", String.class);
        if (role == null) {
            return List.of();
        }
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
}

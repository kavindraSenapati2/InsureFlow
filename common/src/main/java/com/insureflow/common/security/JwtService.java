package com.insureflow.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.security.Keys;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * Stateless HMAC-SHA256 JWT issuer and validator.
 */
public class JwtService {

    private static final String CLAIM_USER_ID = "uid";
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(JwtProperties properties) {
        if (properties == null || properties.getSecret() == null || properties.getSecret().isBlank()) {
            throw new IllegalArgumentException("insureflow.jwt.secret must be configured");
        }
        this.signingKey = resolveKey(properties.getSecret().trim());
        this.expirationMs = properties.getExpirationMs();
    }

    private SecretKey resolveKey(String rawSecret) {
        byte[] keyBytes;
        try {
            byte[] decoded = Decoders.BASE64.decode(rawSecret);
            keyBytes = decoded.length >= 32 ? decoded : rawSecret.getBytes(StandardCharsets.UTF_8);
        } catch (DecodingException | IllegalArgumentException ex) {
            keyBytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        }
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must decode to at least 256 bits (32 bytes)");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(UserPrincipal principal) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(principal.username())
                .claim(CLAIM_USER_ID, principal.userId())
                .claim(CLAIM_EMAIL, principal.email())
                .claim(CLAIM_ROLE, principal.role().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMs)))
                .signWith(signingKey)
                .compact();
    }

    public UserPrincipal parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        Number uid = claims.get(CLAIM_USER_ID, Number.class);
        String email = claims.get(CLAIM_EMAIL, String.class);
        String roleName = claims.get(CLAIM_ROLE, String.class);
        if (uid == null || roleName == null || claims.getSubject() == null) {
            throw new JwtException("Missing required claims in JWT");
        }

        Role role = Role.valueOf(roleName);
        return new UserPrincipal(uid.longValue(), claims.getSubject(), email, role);
    }

    public long getExpirationMs() {
        return expirationMs;
    }
}

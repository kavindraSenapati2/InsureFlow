package com.insureflow.common.security;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String RAW_SECRET = "insureflow-super-secure-test-signing-key-256-bits";

    @Test
    void generateAndParseTokenWithRawSecret() {
        JwtService jwtService = new JwtService(new JwtProperties(RAW_SECRET, 60_000L));
        UserPrincipal input = new UserPrincipal(42L, "alice", "alice@insureflow.io", Role.CUSTOMER);

        String token = jwtService.generateToken(input);
        UserPrincipal parsed = jwtService.parseToken(token);

        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.username()).isEqualTo("alice");
        assertThat(parsed.email()).isEqualTo("alice@insureflow.io");
        assertThat(parsed.role()).isEqualTo(Role.CUSTOMER);
    }

    @Test
    void generateAndParseTokenWithBase64Secret() {
        String base64Secret = Base64.getEncoder().encodeToString(RAW_SECRET.getBytes(StandardCharsets.UTF_8));
        JwtService jwtService = new JwtService(new JwtProperties(base64Secret, 60_000L));
        UserPrincipal input = new UserPrincipal(7L, "adj", "adj@insureflow.io", Role.ADJUSTER);

        String token = jwtService.generateToken(input);
        UserPrincipal parsed = jwtService.parseToken(token);

        assertThat(parsed.role()).isEqualTo(Role.ADJUSTER);
        assertThat(parsed.isStaff()).isTrue();
    }

    @Test
    void rejectsExpiredToken() {
        JwtService jwtService = new JwtService(new JwtProperties(RAW_SECRET, -10_000L));
        UserPrincipal input = new UserPrincipal(1L, "admin", "admin@insureflow.io", Role.ADMIN);

        String expiredToken = jwtService.generateToken(input);

        assertThatThrownBy(() -> jwtService.parseToken(expiredToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTamperedToken() {
        JwtService issuer = new JwtService(new JwtProperties(RAW_SECRET, 60_000L));
        JwtService other = new JwtService(new JwtProperties("another-completely-different-secret-key-256-bit", 60_000L));
        String token = issuer.generateToken(new UserPrincipal(1L, "user", "u@insureflow.io", Role.CUSTOMER));

        assertThatThrownBy(() -> other.parseToken(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsWeakOrBlankSecrets() {
        assertThatThrownBy(() -> new JwtService(new JwtProperties("short", 60_000L)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtService(new JwtProperties("   ", 60_000L)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

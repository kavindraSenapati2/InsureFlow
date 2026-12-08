package com.insureflow.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Externalized JWT configuration shared across all services.
 */
@ConfigurationProperties(prefix = "insureflow.jwt")
public class JwtProperties {

    private String secret;
    private long expirationMs = 86_400_000L;

    public JwtProperties() {
    }

    public JwtProperties(String secret, long expirationMs) {
        this.secret = secret;
        this.expirationMs = expirationMs;
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public void setExpirationMs(long expirationMs) {
        this.expirationMs = expirationMs;
    }
}

package com.shortlist.auth;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    private static final int MIN_SECRET_LENGTH = 32;

    private final Environment environment;
    private String secret;
    private long expirationMs = 86_400_000L;

    public JwtProperties(Environment environment) {
        this.environment = environment;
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

    public void validateForStartup() {
        boolean isDev = environment != null && environment.acceptsProfiles(Profiles.of("dev"));
        if (!isDev) {
            if (secret == null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_LENGTH) {
                throw new IllegalStateException(
                        "APP_JWT_SECRET must be set and at least 32 characters outside the 'dev' profile");
            }
        } else if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes for HMAC-SHA256");
        }
    }
}

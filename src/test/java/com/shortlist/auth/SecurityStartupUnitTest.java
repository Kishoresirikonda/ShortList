package com.shortlist.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shortlist.common.exceptions.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;

class SecurityStartupUnitTest {

    @Test
    void jwtStartupValidationFailsOutsideDevWhenSecretMissingOrShort() {
        MockEnvironment prodEnv = new MockEnvironment();

        JwtProperties missing = new JwtProperties(prodEnv);
        missing.setSecret("");
        assertThatThrownBy(() -> new JwtService(missing))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_JWT_SECRET");

        JwtProperties tooShort = new JwtProperties(prodEnv);
        tooShort.setSecret("short-secret-under-32-chars");
        assertThatThrownBy(() -> new JwtService(tooShort))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 characters");

        JwtProperties valid = new JwtProperties(prodEnv);
        valid.setSecret("valid-256-bit-secret-key-with-at-least-32-chars");
        assertThatCode(() -> new JwtService(valid)).doesNotThrowAnyException();
    }

    @Test
    void jwtStartupValidationPassesInDevWithDevSecret() {
        MockEnvironment devEnv = new MockEnvironment().withProperty("spring.profiles.active", "dev");
        devEnv.setActiveProfiles("dev");

        JwtProperties devProps = new JwtProperties(devEnv);
        devProps.setSecret("dev-only-256-bit-secret-key-for-shortlist-local-development-2026");
        assertThatCode(() -> new JwtService(devProps)).doesNotThrowAnyException();
    }

    @Test
    void apiErrorIncludesMessageStatusAndTimestamp() {
        ApiError error = ApiError.of(HttpStatus.BAD_REQUEST, "Validation failed");
        assertThat(error.message()).isEqualTo("Validation failed");
        assertThat(error.status()).isEqualTo(400);
        assertThat(error.timestamp()).isNotNull();
    }
}

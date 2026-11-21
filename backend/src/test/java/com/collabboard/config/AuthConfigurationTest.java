package com.collabboard.config;

import com.collabboard.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import java.util.Base64;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthConfigurationTest {
    private AuthSettings settings(String secret, boolean secure) {
        return new AuthSettings(secret, 15, 7, secure, "Lax", List.of("https://example.test"));
    }

    @Test void rejectsMissingMalformedShortAndTrivialSigningKeys() {
        for (String secret : List.of("", "invalid!", "c2hvcnQ=", Base64.getEncoder().encodeToString(new byte[32]))) {
            assertThatThrownBy(() -> new JwtService(settings(secret, true))).isInstanceOf(RuntimeException.class);
        }
    }

    @Test void productionRequiresSecureCookies() {
        var env = new MockEnvironment();
        env.setActiveProfiles("prod");
        assertThatThrownBy(() -> new SecurityConfig().csrfCookies(settings("", false), env))
                .isInstanceOf(IllegalStateException.class);
    }
}

package com.collabboard.integration;

import com.collabboard.config.AuthSettings;
import com.fasterxml.jackson.databind.*;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class AuthenticationIT extends DatabaseIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired AuthSettings settings;
    private static final AtomicInteger IPS = new AtomicInteger();
    private static final String PASSWORD = "test-password-987";
    private static final String ORIGIN = "http://localhost:3000";

    private String email() { return UUID.randomUUID() + "@example.test"; }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(r -> { r.setRemoteAddr("192.0.2." + IPS.incrementAndGet()); return r; }));
    }

    private MockHttpServletRequestBuilder form(String action, String email, String password) throws Exception {
        var body = new HashMap<String,String>();
        body.put("email", email);
        body.put("password", password);
        if (action.equals("register")) body.put("name", "Tester");
        return post("/api/auth/" + action).contentType("application/json").content(json.writeValueAsBytes(body));
    }

    private record Session(Cookie refresh, Cookie csrf, String jwt) {}
    private Session session(MvcResult result, Cookie previousCsrf) throws Exception {
        var response = result.getResponse();
        var csrf = response.getCookie("XSRF-TOKEN");
        return new Session(response.getCookie("refresh_token"), csrf == null ? previousCsrf : csrf,
                json.readTree(response.getContentAsString()).get("accessToken").asText());
    }

    private Session register(String email) throws Exception {
        return session(send(form("register", email, PASSWORD)).andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/me")).andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn(), null);
    }

    private MockHttpServletRequestBuilder cookiePost(String action, Session session) {
        return post("/api/auth/" + action).cookie(session.refresh, session.csrf)
                .header("X-XSRF-TOKEN", session.csrf.getValue());
    }

    @Test void registerLoginAndCurrentUser() throws Exception {
        String email = email();
        var signed = register(email);
        var hash = db.queryForObject("select password_hash from users where email = ?", String.class, email);
        assertThat(hash).startsWith("$2").isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD, hash)).isTrue();
        assertThat(signed.refresh.isHttpOnly()).isTrue();
        assertThat(signed.refresh.getSecure()).isTrue();
        assertThat(signed.refresh.getPath()).isEqualTo("/api/auth");
        assertThat(signed.refresh.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(signed.refresh.getMaxAge()).isEqualTo(7 * 86400);
        assertThat(signed.csrf.isHttpOnly()).isFalse();
        assertThat(signed.csrf.getSecure()).isTrue();
        assertThat(signed.csrf.getPath()).isEqualTo("/");
        var login = send(form("login", email.toUpperCase(Locale.ROOT), PASSWORD)).andExpect(status().isOk()).andReturn();
        var current = session(login, null);
        send(get("/api/me").cookie(current.csrf).header("Authorization", "Bearer " + current.jwt)).andExpect(status().isOk())
                .andExpect(cookie().doesNotExist("XSRF-TOKEN"))
                .andExpect(jsonPath("$.email").value(email)).andExpect(jsonPath("$.passwordHash").doesNotExist());
        var claims = Jwts.parser().verifyWith(key()).build().parseSignedClaims(current.jwt).getPayload();
        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime()).isEqualTo(900000);
    }

    @Test void rejectsInvalidRegistrationAndDuplicateEmail() throws Exception {
        String email = email();
        send(form("register", email, "weak")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("password"));
        send(form("register", "invalid", PASSWORD)).andExpect(status().isBadRequest());
        send(form("register", email, "é".repeat(37))).andExpect(status().isBadRequest());
        register(email);
        send(form("register", email.toUpperCase(Locale.ROOT), PASSWORD)).andExpect(status().isConflict());
    }

    @Test void loginFailuresAreIndistinguishable() throws Exception {
        String email = email();
        register(email);
        for (String address : List.of(email, email())) {
            send(form("login", address, "wrong-password")).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.detail").value("Invalid email or password."));
        }
    }

    private SecretKeySpec key() {
        return new SecretKeySpec(Base64.getDecoder().decode(settings.jwtSecret()), "HmacSHA256");
    }

    @Test void rejectsMissingExpiredTamperedAndWrongTypeAccessTokens() throws Exception {
        var signed = register(email());
        String expired = Jwts.builder().subject(UUID.randomUUID().toString()).claim("type", "access")
                .issuedAt(Date.from(Instant.now().minusSeconds(100))).expiration(Date.from(Instant.now().minusSeconds(1)))
                .signWith(key(), Jwts.SIG.HS256).compact();
        String wrongType = Jwts.builder().subject(UUID.randomUUID().toString()).claim("type", "refresh")
                .issuedAt(new Date()).expiration(Date.from(Instant.now().plusSeconds(100))).signWith(key(), Jwts.SIG.HS256).compact();
        String tampered = signed.jwt.substring(0, signed.jwt.lastIndexOf('.') + 1) + "A".repeat(43);
        send(get("/api/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        for (String invalid : List.of(expired, wrongType, tampered, "invalid")) {
            send(get("/api/me").header("Authorization", "Bearer " + invalid)).andExpect(status().isUnauthorized());
        }
        send(get("/actuator/info").header("Authorization", "Bearer " + signed.jwt))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private String digest(Cookie token) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getValue().getBytes(StandardCharsets.UTF_8)));
    }

    @Test void rotatesHashLinksReplacementAndCommitsFamilyRevocationOnReuse() throws Exception {
        String email = email();
        var signed = register(email);
        assertThat(Base64.getUrlDecoder().decode(signed.refresh.getValue())).hasSize(32);
        assertThat(db.queryForObject("select token_hash from refresh_tokens where token_hash = ?", String.class,
                digest(signed.refresh))).isEqualTo(digest(signed.refresh)).isNotEqualTo(signed.refresh.getValue());
        var next = session(send(cookiePost("refresh", signed).header("Origin", ORIGIN))
                .andExpect(status().isOk()).andReturn(), signed.csrf);
        assertThat(next.refresh.getValue()).isNotEqualTo(signed.refresh.getValue());
        assertThat(db.queryForObject("""
                select count(*) from refresh_tokens old join refresh_tokens child on old.replaced_by_id = child.id
                where old.family_id = child.family_id and old.revoked_at is not null and child.revoked_at is null
                  and old.token_hash = ? and child.token_hash = ?
                """, Integer.class, digest(signed.refresh), digest(next.refresh))).isOne();
        var other = session(send(form("login", email, PASSWORD)).andReturn(), null);
        send(cookiePost("refresh", signed)).andExpect(status().isUnauthorized());
        send(cookiePost("refresh", next)).andExpect(status().isUnauthorized());
        send(cookiePost("refresh", other)).andExpect(status().isOk());
    }

    @Test void simultaneousRefreshHasOneWinnerAndLeavesFamilyRevoked() throws Exception {
        var signed = register(email());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> rotate = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new TimeoutException();
                return send(cookiePost("refresh", signed)).andReturn();
            };
            var a = pool.submit(rotate);
            var b = pool.submit(rotate);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var results = List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
            assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(200, 401);
            var winner = session(results.stream().filter(r -> r.getResponse().getStatus() == 200).findFirst().orElseThrow(), signed.csrf);
            send(cookiePost("refresh", winner)).andExpect(status().isUnauthorized());
        }
    }

    @Test void expiredUnknownAndAbsentRefreshTokensAreUnauthorized() throws Exception {
        var signed = register(email());
        db.update("update refresh_tokens set expires_at=now()-interval '1 minute' where token_hash=?", digest(signed.refresh));
        send(cookiePost("refresh", signed)).andExpect(status().isUnauthorized());
        send(cookiePost("refresh", new Session(new Cookie("refresh_token", "A".repeat(43)), signed.csrf, "")))
                .andExpect(status().isUnauthorized());
        send(post("/api/auth/refresh").cookie(signed.csrf).header("X-XSRF-TOKEN", signed.csrf.getValue()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest @ValueSource(strings={"refresh", "logout"})
    void cookieEndpointsRequireMatchingHeaderAndTrustedOriginOrReferer(String action) throws Exception {
        var signed = register(email());
        var path = "/api/auth/" + action;
        send(post(path).cookie(signed.refresh, signed.csrf)).andExpect(status().isForbidden());
        send(post(path).cookie(signed.refresh, signed.csrf).param("_csrf", signed.csrf.getValue())).andExpect(status().isForbidden());
        send(post(path).cookie(signed.refresh, signed.csrf).header("X-XSRF-TOKEN", "mismatch")).andExpect(status().isForbidden());
        send(cookiePost(action, signed).header("Origin", "https://other.example")).andExpect(status().isForbidden());
        send(cookiePost(action, signed).header("Referer", "https://other.example/path")).andExpect(status().isForbidden());
        send(cookiePost(action, signed).header("Referer", ORIGIN + "/board")).andExpect(status().is2xxSuccessful());
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void deniedRequestLogsCorrelationWithoutCredentials(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        String email = email();
        var signed = register(email);
        var denied = send(cookiePost("refresh", signed).header("Origin", "https://other.example"))
                .andExpect(status().isForbidden()).andReturn();
        String requestId = denied.getResponse().getHeader("X-Request-Id");
        assertThat(requestId).isNotBlank();
        assertThat(output.getAll()).contains(requestId, "request_denied")
                .doesNotContain(email, PASSWORD, signed.jwt, signed.refresh.getValue(), signed.csrf.getValue());
    }

    @Test void logoutRevokesFamilyAndClearsCookies() throws Exception {
        var signed = register(email());
        send(cookiePost("logout", signed).header("Origin", ORIGIN)).andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("refresh_token", 0)).andExpect(cookie().maxAge("XSRF-TOKEN", 0));
        send(cookiePost("refresh", signed)).andExpect(status().isUnauthorized());
    }

    @Test void rateLimitsIndependentlyByEmailAndIp() throws Exception {
        String address = email();
        for (int i = 0; i < 10; i++) send(form("login", address, PASSWORD)).andExpect(status().isUnauthorized());
        send(form("login", address, PASSWORD)).andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60")).andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        for (int i = 0; i < 10; i++)
            mvc.perform(form("register", email(), "weak")).andExpect(status().isBadRequest());
        mvc.perform(form("register", email(), "weak")).andExpect(status().isTooManyRequests());
    }
}

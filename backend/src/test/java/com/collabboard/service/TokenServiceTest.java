package com.collabboard.service;

import com.collabboard.config.AuthSettings;
import com.collabboard.entity.*;
import com.collabboard.repository.*;
import com.collabboard.security.AuthRateLimiter;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class TokenServiceTest {
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AuthRateLimiter limiter = mock(AuthRateLimiter.class);
    private final TokenService service = new TokenService(tokens, users,
            new AuthSettings("", 15, 7, true, "Lax", List.of("https://example.test")), limiter);
    private final String raw = "a".repeat(43);

    private RefreshToken locked() {
        var row = new RefreshToken();
        var user = new User();
        user.setEmail("member@example.test");
        UUID id = UUID.randomUUID();
        row.setUser(user);
        row.setFamilyId(UUID.randomUUID());
        row.setExpiresAt(Instant.now().plusSeconds(60));
        when(tokens.ownerId(TokenService.hash(raw))).thenReturn(Optional.of(id));
        when(users.lockById(id)).thenReturn(Optional.of(user));
        when(tokens.lockByHash(TokenService.hash(raw))).thenReturn(Optional.of(row));
        return row;
    }

    @Test void rotationRetainsFamilyAndLinksHashedSuccessor() {
        var old = locked();
        when(tokens.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var next = service.rotate(raw).orElseThrow();
        verify(limiter).check("refresh-email", "member@example.test");
        assertThat(old.getRevokedAt()).isNotNull();
        assertThat(old.getReplacedBy()).isSameAs(next.row());
        assertThat(next.row().getFamilyId()).isEqualTo(old.getFamilyId());
        assertThat(next.row().getTokenHash()).isEqualTo(TokenService.hash(next.raw()));
    }

    @Test void reuseRevokesFamilyWithoutIssuingAnotherToken() {
        var old = locked();
        old.setRevokedAt(Instant.now());
        assertThat(service.rotate(raw)).isEmpty();
        verify(tokens).revokeFamily(eq(old.getFamilyId()), any());
        verify(tokens, never()).save(any());
    }
}

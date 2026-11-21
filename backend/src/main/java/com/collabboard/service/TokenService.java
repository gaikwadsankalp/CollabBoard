package com.collabboard.service;

import com.collabboard.config.AuthSettings;
import com.collabboard.entity.*;
import com.collabboard.repository.*;
import com.collabboard.security.AuthRateLimiter;
import org.slf4j.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class TokenService {
    private static final Logger LOG = LoggerFactory.getLogger(TokenService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final AuthSettings settings;
    private final AuthRateLimiter limiter;

    public TokenService(RefreshTokenRepository tokens, UserRepository users, AuthSettings settings, AuthRateLimiter limiter) {
        this.tokens = tokens;
        this.users = users;
        this.settings = settings;
        this.limiter = limiter;
    }

    public record Issued(User user, String raw, RefreshToken row) {
        @Override public String toString() { return "Issued[redacted]"; }
    }

    @Transactional
    public Issued open(User user) { return issue(user, UUID.randomUUID()); }

    private Issued issue(User user, UUID family) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var row = new RefreshToken();
        row.setUser(user);
        row.setFamilyId(family);
        row.setTokenHash(hash(raw));
        row.setExpiresAt(Instant.now().plus(settings.refreshDays(), ChronoUnit.DAYS));
        return new Issued(user, raw, tokens.save(row));
    }

    static String hash(String raw) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private Optional<RefreshToken> lock(String raw) {
        if (raw == null || raw.length() != 43) return Optional.empty();
        String digest = hash(raw);
        // Serialize rotation, replay and logout even when they present different rows of one family.
        // Read only the user ID before locking, so the persistence context cannot cache stale token state.
        return tokens.ownerId(digest).flatMap(users::lockById).flatMap(user -> tokens.lockByHash(digest));
    }

    @Transactional
    public Optional<Issued> rotate(String raw) {
        var found = lock(raw);
        if (found.isEmpty()) return Optional.empty();
        RefreshToken old = found.get();
        if (old.getRevokedAt() != null) {
            tokens.revokeFamily(old.getFamilyId(), Instant.now());
            LOG.warn("refresh_reuse family_revoked");
            return Optional.empty(); // The controller returns 401 after this transaction commits.
        }
        limiter.check("refresh-email", old.getUser().getEmail());
        if (!old.getExpiresAt().isAfter(Instant.now())) return Optional.empty();
        Issued next = issue(old.getUser(), old.getFamilyId());
        old.setRevokedAt(Instant.now());
        old.setReplacedBy(next.row());
        return Optional.of(next);
    }

    @Transactional
    public boolean logout(String raw) {
        var found = lock(raw);
        if (found.isEmpty()) return false;
        var token = found.get();
        boolean valid = token.getRevokedAt() == null && token.getExpiresAt().isAfter(Instant.now());
        tokens.revokeFamily(token.getFamilyId(), Instant.now());
        return valid;
    }

    @Scheduled(fixedDelayString = "PT24H")
    @Transactional
    public void cleanup() { tokens.removeOld(Instant.now().minus(7, ChronoUnit.DAYS)); }
}

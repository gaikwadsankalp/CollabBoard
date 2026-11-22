package com.collabboard.security;

import com.collabboard.config.AuthSettings;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtParser;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final JwtParser parser;
    private final int minutes;

    public JwtService(AuthSettings settings) {
        byte[] bytes = Base64.getDecoder().decode(settings.jwtSecret());
        if (bytes.length < 32) throw new IllegalStateException("JWT_SECRET requires at least 32 random bytes encoded in Base64");
        boolean constantKey = true;
        for (byte value : bytes) constantKey &= value == bytes[0];
        if (constantKey) throw new IllegalStateException("Generate JWT_SECRET with a secure random generator");
        key = new SecretKeySpec(bytes, "HmacSHA256");
        minutes = settings.accessMinutes();
        parser = Jwts.parser().verifyWith(key).sig().clear().add(Jwts.SIG.HS256).and()
                .require("type", "access").build();
    }

    public String issue(UUID userId) {
        Instant now = Instant.now();
        return Jwts.builder().subject(userId.toString()).issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(minutes, ChronoUnit.MINUTES))).claim("type", "access")
                .id(UUID.randomUUID().toString()).signWith(key, Jwts.SIG.HS256).compact();
    }

    public UUID authenticate(String token) {
        return verify(token).userId();
    }

    public record Access(UUID userId, Instant expiresAt) {}

    public Access verify(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || claims.getIssuedAt() == null || claims.getSubject() == null)
            throw new IllegalArgumentException("Missing access claims");
        return new Access(UUID.fromString(claims.getSubject()), claims.getExpiration().toInstant());
    }
}

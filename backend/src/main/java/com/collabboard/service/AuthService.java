package com.collabboard.service;

import com.collabboard.entity.User;
import com.collabboard.repository.UserRepository;
import com.collabboard.exception.AuthProblem;
import com.collabboard.security.AuthRateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final AuthRateLimiter limiter;
    private final JdbcClient db;
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwords, TokenService tokens, AuthRateLimiter limiter, JdbcClient db) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.limiter = limiter;
        this.db = db;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public TokenService.Issued register(String name, String email, String password) {
        email = email.toLowerCase(Locale.ROOT);
        limiter.check("register-email", email);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new AuthProblem(HttpStatus.BAD_REQUEST, "VALIDATION", "Password exceeds 72 UTF-8 bytes.");
        var id = db.sql("""
                insert into users(name,email,password_hash) values (:name,:email,:hash)
                on conflict (lower(email)) do nothing returning id
                """).param("name", name).param("email", email).param("hash", passwords.encode(password))
                .query(UUID.class).optional().orElseThrow(() ->
                        new AuthProblem(HttpStatus.CONFLICT, "EMAIL_EXISTS", "Email already registered."));
        return tokens.open(currentUser(id));
    }

    @Transactional
    public TokenService.Issued login(String email, String password) {
        limiter.check("login-email", email.toLowerCase(Locale.ROOT));
        var user = users.findByEmailIgnoreCase(email);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72 ||
                !passwords.matches(password, user.map(User::getPasswordHash).orElse(dummyHash)) || user.isEmpty())
            throw new AuthProblem(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password.");
        return tokens.open(user.get());
    }

    public User currentUser(UUID id) { return users.findById(id).orElseThrow(AuthProblem::unauthenticated); }
}

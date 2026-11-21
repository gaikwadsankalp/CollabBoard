package com.collabboard.controller;

import com.collabboard.config.AuthSettings;
import com.collabboard.dto.request.LoginRequest;
import com.collabboard.dto.request.RegisterRequest;
import com.collabboard.dto.response.AccountResponse;
import com.collabboard.dto.response.SessionResponse;
import com.collabboard.exception.AuthProblem;
import com.collabboard.security.JwtService;
import com.collabboard.service.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final AuthService auth;
    private final TokenService tokens;
    private final JwtService jwt;
    private final AuthSettings settings;
    private final CookieCsrfTokenRepository csrf;

    public AuthController(AuthService auth, TokenService tokens, JwtService jwt, AuthSettings settings, CookieCsrfTokenRepository csrf) {
        this.auth = auth;
        this.tokens = tokens;
        this.jwt = jwt;
        this.settings = settings;
        this.csrf = csrf;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<SessionResponse> register(@RequestBody @Valid RegisterRequest input, HttpServletRequest request, HttpServletResponse response) {
        var issued = auth.register(input.name(), input.email(), input.password());
        csrf.saveToken(csrf.generateToken(request), request, response);
        return ResponseEntity.created(URI.create("/api/me")).body(session(issued, response));
    }

    @PostMapping("/auth/login")
    public SessionResponse login(@RequestBody @Valid LoginRequest input, HttpServletRequest request, HttpServletResponse response) {
        var issued = auth.login(input.email(), input.password());
        csrf.saveToken(csrf.generateToken(request), request, response);
        return session(issued, response);
    }

    @PostMapping("/auth/refresh")
    public SessionResponse refresh(@CookieValue(name="refresh_token", required=false) String raw, HttpServletResponse response) {
        return session(tokens.rotate(raw).orElseThrow(AuthProblem::unauthenticated), response);
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<Void> logout(@CookieValue(name="refresh_token", required=false) String raw,
                                       HttpServletRequest request, HttpServletResponse response) {
        boolean valid = tokens.logout(raw);
        refreshCookie("", Duration.ZERO, response);
        csrf.saveToken(null, request, response);
        if (!valid) throw AuthProblem.unauthenticated();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public AccountResponse me(@AuthenticationPrincipal UUID userId) { return AccountResponse.from(auth.currentUser(userId)); }

    private SessionResponse session(TokenService.Issued issued, HttpServletResponse response) {
        refreshCookie(issued.raw(), Duration.ofDays(settings.refreshDays()), response);
        return new SessionResponse(jwt.issue(issued.user().getId()), AccountResponse.from(issued.user()));
    }

    private void refreshCookie(String raw, Duration age, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("refresh_token", raw).httpOnly(true)
                .secure(settings.secure()).sameSite(settings.sameSite()).path("/api/auth").maxAge(age).build().toString());
    }
}

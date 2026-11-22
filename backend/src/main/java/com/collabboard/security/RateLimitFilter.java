package com.collabboard.security;

import com.collabboard.config.AuthSettings;
import com.collabboard.exception.AuthProblem;
import com.collabboard.exception.GlobalExceptionHandler;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.net.URI;
import java.util.Map;

public class RateLimitFilter extends OncePerRequestFilter {
    private final AuthSettings settings;
    private final AuthRateLimiter limiter;
    private final GlobalExceptionHandler errors;
    private final Map<String, RequestMatcher> routes;

    public RateLimitFilter(AuthSettings settings, AuthRateLimiter limiter, GlobalExceptionHandler errors) {
        this.settings = settings;
        this.limiter = limiter;
        this.errors = errors;
        var paths = PathPatternRequestMatcher.withDefaults();
        routes = Map.of("invitation-accept", paths.matcher(HttpMethod.POST, "/api/invitations/accept"),
                "register", paths.matcher(HttpMethod.POST, "/api/auth/register"),
                "login", paths.matcher(HttpMethod.POST, "/api/auth/login"),
                "refresh", paths.matcher(HttpMethod.POST, "/api/auth/refresh"),
                "logout", paths.matcher(HttpMethod.POST, "/api/auth/logout"));
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        try {
            for (var route : routes.entrySet()) {
                if (!route.getValue().matches(request)) continue;
                String action = route.getKey();
                if (!action.equals("logout")) limiter.check(action + "-ip", request.getRemoteAddr());
                if (action.equals("refresh") || action.equals("logout")) validateOrigin(request);
                break;
            }
        } catch (AuthProblem error) {
            errors.write(response, error);
            return;
        }
        chain.doFilter(request, response);
    }

    private void validateOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (origin == null && request.getHeader("Referer") != null) {
            try {
                URI uri = URI.create(request.getHeader("Referer"));
                if (uri.getHost() == null || uri.getUserInfo() != null) throw AuthProblem.forbidden();
                origin = uri.getScheme() + "://" + uri.getRawAuthority();
            } catch (IllegalArgumentException ex) { throw AuthProblem.forbidden(); }
        }
        if (origin != null && !settings.origins().contains(origin)) throw AuthProblem.forbidden();
    }
}

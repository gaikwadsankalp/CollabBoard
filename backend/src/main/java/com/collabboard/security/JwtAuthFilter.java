package com.collabboard.security;

import com.collabboard.exception.*;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;

public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final GlobalExceptionHandler errors;

    public JwtAuthFilter(JwtService jwt, GlobalExceptionHandler errors) { this.jwt = jwt; this.errors = errors; }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null) {
            try {
                if (!header.startsWith("Bearer ")) throw new IllegalArgumentException();
                var userId = jwt.authenticate(header.substring(7));
                SecurityContextHolder.getContext().setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(userId, null, List.of()));
            } catch (JwtException | IllegalArgumentException ex) {
                errors.write(response, AuthProblem.unauthenticated());
                return;
            }
        }
        chain.doFilter(request, response);
    }
}

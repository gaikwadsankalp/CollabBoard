package com.collabboard.config;

import com.collabboard.exception.*;
import com.collabboard.security.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.*;
import org.springframework.web.filter.CorsFilter;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.io.IOException;
import java.util.List;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(AuthSettings.class)
public class SecurityConfig {
    @Bean PasswordEncoder passwords() { return new BCryptPasswordEncoder(12); }

    @Bean CookieCsrfTokenRepository csrfCookies(AuthSettings settings, Environment env) {
        if (env.matchesProfiles("prod") && !settings.secure())
            throw new IllegalStateException("Production requires Secure cookies");
        var repo = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repo.setCookieCustomizer(cookie -> cookie.path("/").secure(settings.secure()).sameSite(settings.sameSite()));
        return repo;
    }

    @Bean SecurityFilterChain chain(HttpSecurity http, Environment env, AuthSettings settings, CookieCsrfTokenRepository csrfCookies,
                                    com.collabboard.service.OrgAccessService orgAccess, JwtService jwt, AuthRateLimiter limiter, GlobalExceptionHandler errors) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher refresh = paths.matcher(HttpMethod.POST, "/api/auth/refresh");
        RequestMatcher logout = paths.matcher(HttpMethod.POST, "/api/auth/logout");
        var headerOnly = new CsrfTokenRequestAttributeHandler() {
            @Override public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
                return request.getHeader(token.getHeaderName());
            }
        };
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(settings.origins());
        cors.setAllowCredentials(true);
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-XSRF-TOKEN"));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        var corsFilter = new CorsFilter(source);
        corsFilter.setCorsProcessor(new DefaultCorsProcessor() {
            @Override protected void rejectRequest(ServerHttpResponse response) throws IOException {
                org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn("request_denied code=CORS_ORIGIN");
                response.setStatusCode(HttpStatus.FORBIDDEN);
                response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
                response.getBody().write("{\"status\":403,\"title\":\"Forbidden\",\"code\":\"FORBIDDEN\"}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                response.flush();
            }
        });
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.disable()).logout(c -> c.disable())
                .csrf(c -> c.csrfTokenRepository(csrfCookies).csrfTokenRequestHandler(headerOnly)
                                                // Login and registration issue a fresh CSRF cookie explicitly. A bearer request
                        // authenticates on every call and must preserve that cookie for the next refresh.
                        .sessionAuthenticationStrategy(new org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy())
                        .requireCsrfProtectionMatcher(r -> refresh.matches(r) || logout.matches(r)))
                .headers(h -> h.referrerPolicy(p -> p.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .exceptionHandling(e -> e.authenticationEntryPoint((r,s,x) -> errors.write(s, AuthProblem.unauthenticated()))
                        .accessDeniedHandler((r,s,x) -> errors.write(s, AuthProblem.forbidden())))
                .authorizeHttpRequests(a -> a.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/v3/api-docs").access((authentication, context) ->
                                new org.springframework.security.authorization.AuthorizationDecision(env.matchesProfiles("dev & !prod")))
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login",
                                "/api/auth/refresh", "/api/auth/logout").permitAll()
                        .requestMatchers("/ws", "/ws/**").permitAll()
                        .requestMatchers("/api/projects/*", "/api/projects/*/tasks", "/api/projects/*/board", "/api/tasks/*", "/api/tasks/*/move",
                                "/api/tasks/*/comments", "/api/tasks/*/history", "/api/projects/*/activity", "/api/comments/*").authenticated()
                        .requestMatchers("/api/organizations", "/api/organizations/**", "/api/invitations/accept").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/me").authenticated().anyRequest().denyAll())
                .addFilterBefore(new OrgContextFilter(orgAccess, errors), org.springframework.security.web.access.intercept.AuthorizationFilter.class)
                .addFilterAt(corsFilter, CorsFilter.class)
                .addFilterBefore(new RateLimitFilter(settings, limiter, errors), CsrfFilter.class)
                .addFilterBefore(new JwtAuthFilter(jwt, errors), UsernamePasswordAuthenticationFilter.class).build();
    }
}

package com.collabboard.security;

import com.collabboard.exception.*;
import com.collabboard.service.OrgAccessService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;

public class OrgContextFilter extends OncePerRequestFilter {
    private final RequestMatcher scoped = PathPatternRequestMatcher.withDefaults().matcher("/api/{kind}/{id}/**");
    private final OrgAccessService access;
    private final GlobalExceptionHandler errors;

    public OrgContextFilter(OrgAccessService access, GlobalExceptionHandler errors) { this.access = access; this.errors = errors; }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        var match = scoped.matcher(request);
        if (authentication != null && authentication.getPrincipal() instanceof UUID actor && match.isMatch()) {
            String kind = match.getVariables().get("kind");
            if (java.util.Set.of("organizations", "projects", "tasks", "comments").contains(kind)) {
                try {
                    UUID id = UUID.fromString(match.getVariables().get("id"));
                    request.setAttribute(OrgContext.class.getName(), access.resourceContext(kind, id, actor));
                } catch (IllegalArgumentException ex) {
                    errors.write(response, OrgAccessService.missing()); return;
                } catch (AuthProblem ex) { errors.write(response, ex); return; }
            }
        }
        chain.doFilter(request, response);
    }
}

package com.collabboard.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import java.io.IOException;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ObjectMapper mapper;
    public GlobalExceptionHandler(ObjectMapper mapper) { this.mapper = mapper; }

    private ProblemDetail problem(AuthProblem error) {
        LOG.warn("request_denied code={} status={}", error.code, error.status.value());
        ProblemDetail body = ProblemDetail.forStatusAndDetail(error.status, error.getMessage());
        body.setProperty("code", error.code);
        if (error instanceof StaleTask stale) body.setProperty("currentTask", stale.currentTask);
        return body;
    }

    @ExceptionHandler(AuthProblem.class)
    public ResponseEntity<ProblemDetail> handle(AuthProblem error) {
        var response = ResponseEntity.status(error.status);
        if (error.status == HttpStatus.TOO_MANY_REQUESTS) response.header("Retry-After", "60");
        if (error.status == HttpStatus.UNAUTHORIZED) response.header("WWW-Authenticate", "Bearer");
        return response.body(problem(error));
    }

    public void write(HttpServletResponse response, AuthProblem error) throws IOException {
        response.setStatus(error.status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (error.status == HttpStatus.UNAUTHORIZED) response.setHeader("WWW-Authenticate", "Bearer");
        if (error.status == HttpStatus.TOO_MANY_REQUESTS) response.setHeader("Retry-After", "60");
        mapper.writeValue(response.getOutputStream(), problem(error));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ProblemDetail detail = ProblemDetail.forStatus(status);
        detail.setProperty("code", status.value() == 400 ? "VALIDATION" : "HTTP_" + status.value());
        if (ex instanceof MethodArgumentNotValidException invalid) {
            detail.setProperty("errors", invalid.getBindingResult().getFieldErrors().stream()
                    .map(f -> Map.of("field", f.getField(), "message", String.valueOf(f.getDefaultMessage()))).toList());
        }
        return super.handleExceptionInternal(ex, detail, headers, status, request);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> forbidden() { return handle(AuthProblem.forbidden()); }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<ProblemDetail> unauthorized() { return handle(AuthProblem.unauthenticated()); }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> unexpected(Exception error) {
        LOG.error("request_failed exception={}", error.getClass().getSimpleName());
        return handle(new AuthProblem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Request could not be completed."));
    }
}

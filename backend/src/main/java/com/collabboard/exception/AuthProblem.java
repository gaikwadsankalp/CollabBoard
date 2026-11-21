package com.collabboard.exception;

import org.springframework.http.HttpStatus;

public class AuthProblem extends RuntimeException {
    public final HttpStatus status;
    public final String code;

    public AuthProblem(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    public static AuthProblem unauthenticated() {
        return new AuthProblem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required.");
    }

    public static AuthProblem forbidden() {
        return new AuthProblem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Request denied.");
    }
}

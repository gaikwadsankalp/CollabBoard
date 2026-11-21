package com.collabboard.dto.response;

public record SessionResponse(String accessToken, AccountResponse user) {
    @Override public String toString() { return "SessionResponse[redacted]"; }
}

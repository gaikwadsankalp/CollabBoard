package com.collabboard.dto.request;

import jakarta.validation.constraints.*;

public record LoginRequest(@NotBlank @Email @Size(max = 255) String email,
                           @NotNull @Size(min = 1, max = 72) String password) {
    @Override public String toString() { return "LoginRequest[redacted]"; }
}

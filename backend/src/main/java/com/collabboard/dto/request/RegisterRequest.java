package com.collabboard.dto.request;

import jakarta.validation.constraints.*;

public record RegisterRequest(@NotBlank @Size(max = 100) String name,
                              @NotBlank @Email @Size(max = 255) String email,
                              @NotNull @Size(min = 8, max = 72) String password) {
    @Override public String toString() { return "RegisterRequest[redacted]"; }
}

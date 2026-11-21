package com.collabboard.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("auth")
public record AuthSettings(String jwtSecret, int accessMinutes, int refreshDays,
                           boolean secure, String sameSite, List<String> origins) {
    public AuthSettings {
        if (accessMinutes <= 0 || refreshDays <= 0) throw new IllegalArgumentException("Positive token lifetimes required");
        if (!List.of("Strict", "Lax").contains(sameSite)) throw new IllegalArgumentException("Use Strict or Lax cookies");
        if (origins.isEmpty() || origins.contains("*")) throw new IllegalArgumentException("Explicit public origins required");
    }
    @Override public String toString() { return "AuthSettings[redacted]"; }
}

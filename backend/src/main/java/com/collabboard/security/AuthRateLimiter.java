package com.collabboard.security;

import com.collabboard.exception.AuthProblem;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

@Component
public class AuthRateLimiter {
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(1);
    private static final int MAX_KEYS = 20_000;
    private final LinkedHashMap<String, Counter> counts = new LinkedHashMap<>();

    private static class Counter {
        final long opened = System.nanoTime();
        int attempts;
    }

    public synchronized void check(String scope, String subject) {
        long now = System.nanoTime();
        while (!counts.isEmpty() && now - counts.firstEntry().getValue().opened >= WINDOW)
            counts.pollFirstEntry();
        String key = scope + ":" + subject;
        Counter counter = counts.get(key);
        if (counter == null) {
            if (counts.size() >= MAX_KEYS) throw limited();
            counter = new Counter();
            counts.put(key, counter);
        }
        if (counter.attempts >= 10) throw limited();
        counter.attempts++;
    }

    private AuthProblem limited() {
        return new AuthProblem(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests. Try again later.");
    }
}

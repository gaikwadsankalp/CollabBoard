package com.collabboard.security;

import com.collabboard.exception.AuthProblem;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.slf4j.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.HexFormat;
import java.security.*;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

@Component
public class AuthRateLimiter {
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(1);
    private static final int MAX_KEYS = 20_000;
    private final LinkedHashMap<String, Counter> counts = new LinkedHashMap<>();

    private static final Logger LOG = LoggerFactory.getLogger(AuthRateLimiter.class);
    private static final DefaultRedisScript<Long> COUNT = new DefaultRedisScript<>("""
            local hits = redis.call('INCR', KEYS[1])
            if hits == 1 then redis.call('PEXPIRE', KEYS[1], 60000) end
            local floor = tonumber(ARGV[1])
            if hits < floor then
              redis.call('SET', KEYS[1], floor, 'KEEPTTL')
              return floor
            end
            return hits
            """, Long.class);
    private final StringRedisTemplate redis;
    private final AtomicBoolean unavailable = new AtomicBoolean();

    public AuthRateLimiter(StringRedisTemplate redis) { this.redis = redis; }

    private static class Counter {
        final long opened = System.nanoTime();
        int attempts;
        boolean usedFallback;
    }

    public void check(String scope, String subject) {
        String key = "rate:" + scope + ":" + digest(subject);
        Counter local = counter(key);
        if (local == null) {
            // Healthy Redis can serve more keys than the bounded fallback has room to track.
            try { if (checkRedis(key, 0) > 10) throw limited(); }
            catch (DataAccessException failure) { warnUnavailable(); throw limited(); }
            return;
        }
        synchronized (local) {
            int floor = local.usedFallback ? local.attempts + 1 : 0;
            try {
                long hits = checkRedis(key, floor);
                local.attempts = (int) Math.min(hits, 10);
                local.usedFallback = false;
                if (hits > 10) throw limited();
            } catch (DataAccessException failure) {
                warnUnavailable();
                local.usedFallback = true;
                if (local.attempts >= 10) throw limited();
                local.attempts++;
            }
        }
    }

    private long checkRedis(String key, int floor) {
        Long hits = redis.execute(COUNT, List.of(key), Integer.toString(floor));
        if (hits == null) throw limited();
        if (unavailable.getAndSet(false)) LOG.info("redis_rate_limit_recovered");
        return hits;
    }

    private void warnUnavailable() {
        if (unavailable.compareAndSet(false, true)) LOG.warn("redis_rate_limit_unavailable using_local_budget");
    }

    private String digest(String subject) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(subject.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private synchronized Counter counter(String key) {
        long now = System.nanoTime();
        while (!counts.isEmpty() && now - counts.firstEntry().getValue().opened >= WINDOW)
            counts.pollFirstEntry();
        Counter counter = counts.get(key);
        if (counter == null) {
            if (counts.size() >= MAX_KEYS) return null;
            counter = new Counter();
            counts.put(key, counter);
        }
        return counter;
    }

    private AuthProblem limited() {
        return new AuthProblem(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests. Try again later.");
    }
}

package com.meetcode.user.security;

import com.meetcode.user.config.AuthSettings;
import com.meetcode.user.exception.ApiException;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimiter {
    public static final class RateLimited extends ApiException {
        private final long retryAfter;
        RateLimited(long retryAfter) { super(429, "RATE_LIMITED", "Too many requests"); this.retryAfter = retryAfter; }
        public long retryAfter() { return retryAfter; }
    }
    private record Bucket(Instant resetAt, int count) {}
    private final Map<String, Bucket> buckets = new HashMap<>();
    private final AuthSettings settings;
    private final Clock clock;
    public AuthRateLimiter(AuthSettings settings, Clock clock) { this.settings = settings; this.clock = clock; }
    public void account(String action, String identifier) {
        consume("account:" + action + ":" + RefreshSecrets.digest(identifier), settings.rateAccountLimit());
    }
    public void ip(String action, String address) {
        consume("ip:" + action + ":" + RefreshSecrets.digest(address), settings.rateIpLimit());
    }
    private synchronized void consume(String key, int limit) {
        Instant now = clock.instant();
        Bucket current = buckets.get(key);
        if (current == null || !current.resetAt().isAfter(now)) {
            if (buckets.size() >= settings.rateMaxEntries()) {
                buckets.entrySet().removeIf(entry -> !entry.getValue().resetAt().isAfter(now));
                if (buckets.size() >= settings.rateMaxEntries()) throw new RateLimited(settings.rateWindowSeconds());
            }
            buckets.put(key, new Bucket(now.plusSeconds(settings.rateWindowSeconds()), 1));
        } else {
            if (current.count() >= limit) {
                throw new RateLimited(Math.max(1, Duration.between(now, current.resetAt()).getSeconds()));
            }
            buckets.put(key, new Bucket(current.resetAt(), current.count() + 1));
        }
    }
}

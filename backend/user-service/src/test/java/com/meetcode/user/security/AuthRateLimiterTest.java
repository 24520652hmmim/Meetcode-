package com.meetcode.user.security;

import com.meetcode.user.config.AuthSettings;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AuthRateLimiterTest {
    @Test void limitsAccountAndIpSeparatelyAndReturnsRetryAfter() {
        var settings = new AuthSettings("unused", 604800, 12, false, List.of("http://localhost:5173"), 60, 2, 1, 100);
        var limiter = new AuthRateLimiter(settings, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        limiter.account("login", "user");
        assertThatThrownBy(() -> limiter.account("login", "user")).isInstanceOf(AuthRateLimiter.RateLimited.class);
        limiter.account("login", "other");
        limiter.ip("login", "127.0.0.1"); limiter.ip("login", "127.0.0.1");
        assertThatThrownBy(() -> limiter.ip("login", "127.0.0.1")).isInstanceOfSatisfying(
                AuthRateLimiter.RateLimited.class, limited -> assertThat(limited.retryAfter()).isEqualTo(60));
    }
}

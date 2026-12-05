package com.meetcode.user.security;

import com.meetcode.user.config.AuthSettings;
import java.time.*;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class RefreshCookies {
    public static final String NAME = "meetcode_refresh";
    private final AuthSettings settings;
    private final Clock clock;
    public RefreshCookies(AuthSettings settings, Clock clock) { this.settings = settings; this.clock = clock; }
    public ResponseCookie issue(String rawToken, Instant deadline) {
        long remaining = Math.max(0, Duration.between(clock.instant(), deadline).getSeconds());
        return base(rawToken).maxAge(Duration.ofSeconds(Math.min(remaining, settings.refreshTtlSeconds()))).build();
    }
    public ResponseCookie clear() { return base("").maxAge(Duration.ZERO).build(); }
    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(settings.cookieSecure())
                .sameSite("Lax").path("/api/v1/auth");
    }
}

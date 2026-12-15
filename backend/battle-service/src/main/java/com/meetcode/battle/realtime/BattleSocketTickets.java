package com.meetcode.battle.realtime;

import com.meetcode.battle.exception.ApiException;
import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@RestController
@BattleRealtimeEnabled
public class BattleSocketTickets {
    private static final Pattern FORMAT = Pattern.compile("([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})\\.([A-Za-z0-9_-]{43})");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DefaultRedisScript<String> REDEEM = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if not value or string.sub(value, 1, 65) ~= ARGV[1] .. ':' then return nil end
            redis.call('DEL', KEYS[1])
            return string.sub(value, 66)
            """, String.class);

    record Ticket(String ticket, Instant expiresAt) {
        @Override public String toString() { return "Ticket[redacted]"; }
    }

    record Player(UUID id, Instant expiresAt) implements Principal {
        @Override public String getName() { return id.toString(); }
    }

    private final StringRedisTemplate redis;
    private final Clock clock;

    public BattleSocketTickets(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    @PostMapping("/api/v1/battles/websocket-ticket")
    public ResponseEntity<ApiResponse<Ticket>> ticket(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        UUID user = UUID.fromString(jwt.getSubject());
        Instant now = clock.instant();
        Instant sessionExpiry = jwt.getExpiresAt();
        if (sessionExpiry == null || !sessionExpiry.isAfter(now))
            throw new ApiException(401, "UNAUTHENTICATED", "Access token expired");
        Instant ticketExpiry = now.plusSeconds(30);
        if (sessionExpiry.isBefore(ticketExpiry)) ticketExpiry = sessionExpiry;
        Duration ttl = Duration.between(now, ticketExpiry);
        if (ttl.toMillis() == 0) throw new ApiException(401, "UNAUTHENTICATED", "Access token expired");

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        // One outstanding ticket per account bounds Redis state even when issuance is repeated.
        try { redis.opsForValue().set(key(user), digest(secret) + ":" + sessionExpiry.toEpochMilli(), ttl); }
        catch (DataAccessException unavailable) {
            throw new ApiException(503, "BATTLE_REALTIME_UNAVAILABLE", "Battle socket tickets unavailable");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(new Ticket(user + "." + secret, ticketExpiry),
                        (UUID) request.getAttribute(CorrelationIds.HEADER)));
    }

    Player redeem(String value) {
        if (value == null || value.length() != 80) return null;
        var match = FORMAT.matcher(value);
        if (!match.matches()) return null;
        UUID user = UUID.fromString(match.group(1));
        String result = redis.execute(REDEEM, List.of(key(user)), digest(match.group(2)));
        if (result == null) return null;
        Instant expiry = Instant.ofEpochMilli(Long.parseLong(result));
        return expiry.isAfter(clock.instant()) ? new Player(user, expiry) : null;
    }

    private static String key(UUID user) { return "meetcode:battle:ws-ticket:" + user; }

    private static String digest(String secret) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}

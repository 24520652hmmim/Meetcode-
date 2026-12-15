package com.meetcode.battle.matching;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.config.BattleSettings;
import com.meetcode.battle.exception.ApiException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public final class MatchQueue {
    private static final List<String> KEYS = List.of("{meetcode:battle}:age", "{meetcode:battle}:entries",
            "{meetcode:battle}:holds", "{meetcode:battle}:reservations", "{meetcode:battle}:due",
            "{meetcode:battle}:rating", "{meetcode:battle}:rating:PYTHON", "{meetcode:battle}:rating:CPP",
            "{meetcode:battle}:rating:JAVA");
    private static final DefaultRedisScript<String> SCRIPT = new DefaultRedisScript<>();
    static {
        SCRIPT.setLocation(new ClassPathResource("redis/matchmaking.lua"));
        SCRIPT.setResultType(String.class);
    }

    @JsonIgnoreProperties("language")
    public record Player(UUID user, int rating, long enqueuedAt) {}
    public record Reservation(UUID id, Player first, Player second) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final BattleSettings settings;

    public MatchQueue(StringRedisTemplate redis, ObjectMapper mapper, BattleSettings settings) {
        this.redis = redis;
        this.mapper = mapper;
        this.settings = settings;
    }

    public String enqueue(UUID user, int rating) {
        String response = run("enqueue", user.toString(), Integer.toString(rating));
        if ("FULL".equals(response)) throw new ApiException(503, "MATCH_QUEUE_FULL", "Matchmaking queue is full");
        return response;
    }
    public String status(UUID user) { return run("status", user.toString()); }
    public String cancel(UUID user) { return run("cancel", user.toString()); }

    public Reservation reserve() {
        return decode(run("reserve", UUID.randomUUID().toString(), waitMs(),
                Integer.toString(settings.initialRange()), Integer.toString(settings.rangeStep()),
                Long.toString(settings.expandEverySeconds() * 1000L), Integer.toString(settings.maxRange())),
                Reservation.class);
    }

    public List<UUID> due() {
        String raw = run("due");
        if (raw == null || raw.equals("{}")) return List.of(); // Redis Lua encodes an empty table as an object.
        return List.of(decode(raw, UUID[].class));
    }

    public Reservation reservation(UUID id) { return decode(run("reservation", id.toString()), Reservation.class); }

    public void release(UUID id, boolean restoreFirst, boolean restoreSecond) {
        run("release", id.toString(), Boolean.toString(restoreFirst), Boolean.toString(restoreSecond), waitMs());
    }

    private String waitMs() { return Long.toString(settings.maxWaitSeconds() * 1000L); }

    private String run(String... args) {
        try { return redis.execute(SCRIPT, KEYS, (Object[]) args); }
        catch (org.springframework.dao.DataAccessException failure) {
            throw new ApiException(503, "MATCH_QUEUE_UNAVAILABLE", "Matchmaking queue is temporarily unavailable");
        }
    }

    private <T> T decode(String value, Class<T> type) {
        try { return value == null ? null : mapper.readValue(value, type); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("Invalid matchmaking state"); }
    }
}

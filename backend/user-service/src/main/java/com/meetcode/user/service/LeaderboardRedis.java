package com.meetcode.user.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
class LeaderboardRedis {
    private static final String LIVE = "{meetcode:leaderboard}:live:v1";
    // A negative score places the marker after every player, including players rated zero.
    private static final String MARKER = "@rebuild";
    private static final DefaultRedisScript<Long> STAGING = new DefaultRedisScript<>("""
            redis.call('ZADD', KEYS[1], -1, ARGV[1])
            return redis.call('EXPIRE', KEYS[1], 900)
            """, Long.class);
    private static final DefaultRedisScript<Long> PROMOTE = new DefaultRedisScript<>("""
            if not redis.call('ZSCORE', KEYS[1], ARGV[1]) then return 0 end
            redis.call('ZADD', KEYS[1], ARGV[2], ARGV[1])
            redis.call('RENAME', KEYS[1], KEYS[2])
            redis.call('PERSIST', KEYS[2])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> APPLY = new DefaultRedisScript<>("""
            if not redis.call('ZSCORE', KEYS[1], ARGV[1]) then return 0 end
            for i = 2, #ARGV, 2 do
                if ARGV[i+1] == '-' then redis.call('ZREM', KEYS[1], ARGV[i])
                else redis.call('ZADD', KEYS[1], ARGV[i+1], ARGV[i]) end
            end
            return 1
            """, Long.class);
    private static final DefaultRedisScript<List> PAGE = new DefaultRedisScript<>("""
            if not redis.call('ZSCORE', KEYS[1], ARGV[1]) then return {} end
            local total = redis.call('ZCARD', KEYS[1]) - 1
            local result = { tostring(total) }
            local start = tonumber(ARGV[2])
            if start >= total then return result end
            local stop = math.min(total - 1, start + tonumber(ARGV[3]) - 1)
            for _, value in ipairs(redis.call('ZREVRANGE', KEYS[1], start, stop, 'WITHSCORES')) do
                table.insert(result, value)
            end
            return result
            """, List.class);

    record Entry(UUID id, int rating) {}
    record Page(long total, List<Entry> entries) {}

    private final StringRedisTemplate redis;
    LeaderboardRedis(StringRedisTemplate redis) { this.redis = redis; }

    long rebuiltAt() {
        Double marker = redis.opsForZSet().score(LIVE, MARKER);
        return marker == null ? 0 : -marker.longValue();
    }

    String staging() {
        String key = LIVE + ":build:" + UUID.randomUUID();
        // Seed and expire in one Redis operation so a crashed worker leaves no permanent staging key.
        redis.execute(STAGING, List.of(key), MARKER);
        return key;
    }

    void stage(String key, List<LeaderboardStore.Player> players) {
        List<String> args = new ArrayList<>();
        args.add(MARKER);
        for (var player : players) {
            args.add(player.id().toString());
            args.add(Integer.toString(player.rating()));
        }
        if (!apply(key, args)) throw new IllegalStateException("Leaderboard staging key expired");
    }

    boolean promote(String key, long timestamp) {
        return Long.valueOf(1).equals(redis.execute(PROMOTE, List.of(key, LIVE), MARKER, Long.toString(-timestamp)));
    }

    boolean apply(List<LeaderboardStore.Change> changes) {
        List<String> args = new ArrayList<>();
        args.add(MARKER);
        for (var change : changes) {
            args.add(change.id().toString());
            args.add(change.rating() == null ? "-" : change.rating().toString());
        }
        return apply(LIVE, args);
    }

    private boolean apply(String key, List<String> args) {
        return Long.valueOf(1).equals(redis.execute(APPLY, List.of(key), args.toArray()));
    }

    Page page(long offset, int size) {
        List<?> raw = redis.execute(PAGE, List.of(LIVE), MARKER, Long.toString(offset), Integer.toString(size));
        if (raw == null || raw.isEmpty()) return null;
        List<Entry> entries = new ArrayList<>();
        for (int i = 1; i < raw.size(); i += 2) {
            entries.add(new Entry(UUID.fromString((String) raw.get(i)), Integer.parseInt((String) raw.get(i + 1))));
        }
        return new Page(Long.parseLong((String) raw.getFirst()), entries);
    }

}

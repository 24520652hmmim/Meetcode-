package com.meetcode.user.service;

import com.meetcode.common.PageResponse;
import com.meetcode.user.exception.ApiException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class LeaderboardService {
    public record Entry(long rank, UUID userId, String username, String displayName, int rating) {}
    public record Ranking(UUID userId, boolean ranked, Long rank, Integer rating) {}

    private final LeaderboardStore store;
    private final LeaderboardRedis redis;

    LeaderboardService(LeaderboardStore store, LeaderboardRedis redis) {
        this.store = store;
        this.redis = redis;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<Entry> page(int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new ApiException(400, "VALIDATION_ERROR", "Invalid pagination bounds");
        long offset = (long) page * size;
        LeaderboardRedis.Page cached;
        try { cached = redis.page(offset, size); }
        catch (DataAccessException unavailable) { cached = null; }

        if (cached != null) {
            var profiles = store.players(cached.entries().stream().map(LeaderboardRedis.Entry::id).toList()).stream()
                    .collect(Collectors.toMap(LeaderboardStore.Player::id, Function.identity()));
            if (cached.entries().stream().allMatch(row -> profiles.containsKey(row.id())
                    && profiles.get(row.id()).rating() == row.rating())) {
                List<Entry> entries = new ArrayList<>();
                for (var row : cached.entries()) entries.add(entry(offset + entries.size() + 1, profiles.get(row.id())));
                return PageResponse.of(entries, page, size, cached.total());
            }
        }

        List<Entry> entries = new ArrayList<>();
        for (var player : store.page(offset, size)) entries.add(entry(offset + entries.size() + 1, player));
        return PageResponse.of(entries, page, size, store.count());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Ranking rank(UUID user) {
        var players = store.players(List.of(user));
        if (players.isEmpty()) return new Ranking(user, false, null, null);
        var player = players.getFirst();
        return new Ranking(user, true, store.rank(player), player.rating());
    }

    private static Entry entry(long rank, LeaderboardStore.Player player) {
        return new Entry(rank, player.id(), player.username(), player.displayName(), player.rating());
    }
}

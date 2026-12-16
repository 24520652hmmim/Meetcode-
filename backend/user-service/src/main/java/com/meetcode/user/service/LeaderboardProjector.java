package com.meetcode.user.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

@Component
@EnableScheduling
@ConditionalOnProperty(prefix = "meetcode.leaderboard", name = "enabled", havingValue = "true")
public class LeaderboardProjector {
    private static final Duration RECONCILE_INTERVAL = Duration.ofMinutes(5);
    private final LeaderboardStore store;
    private final LeaderboardRedis redis;
    private final Clock clock;
    private final TransactionTemplate snapshots;

    LeaderboardProjector(LeaderboardStore store, LeaderboardRedis redis, Clock clock, PlatformTransactionManager manager) {
        this.store = store;
        this.redis = redis;
        this.clock = clock;
        snapshots = new TransactionTemplate(manager);
        snapshots.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        snapshots.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshots.setReadOnly(true);
    }

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void project() {
        if (!store.lockProjection()) return;
        long now = clock.millis();
        if (now - redis.rebuiltAt() >= RECONCILE_INTERVAL.toMillis()) {
            String staging = redis.staging();
            snapshots.executeWithoutResult(status -> rebuild(staging));
            if (!redis.promote(staging, clock.millis())) throw new IllegalStateException("Leaderboard rebuild could not be promoted");
        }
        var changes = store.pending();
        if (!changes.isEmpty() && redis.apply(changes)) store.acknowledge(changes);
    }

    private void rebuild(String staging) {
        UUID cursor = null;
        while (true) {
            var players = store.rebuildPage(cursor);
            if (players.isEmpty()) break;
            redis.stage(staging, players);
            cursor = players.getLast().id();
        }
    }
}

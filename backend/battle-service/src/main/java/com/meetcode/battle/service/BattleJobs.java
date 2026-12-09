package com.meetcode.battle.service;

import com.meetcode.battle.config.BattleSettings;
import com.meetcode.battle.domain.Battles.State;
import com.meetcode.battle.integration.BattleClients;
import com.meetcode.battle.matching.MatchQueue;
import com.meetcode.battle.repository.BattleStore;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public final class BattleJobs {
    private final BattleSettings settings;
    private final BattleClients clients;
    private final BattleStore store;
    private final BattleService battles;
    private final MatchQueue queue;
    private final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BattleJobs.class);

    public BattleJobs(BattleSettings settings, BattleClients clients, BattleStore store, BattleService battles,
                      MatchQueue queue) {
        this.settings = settings;
        this.clients = clients;
        this.store = store;
        this.battles = battles;
        this.queue = queue;
    }

    @Scheduled(fixedDelay = 1000)
    public void match() {
        if (!settings.enabled()) return;
        for (var id : queue.due()) battles.releaseMatch(id);
        var reservation = queue.reserve();
        if (reservation == null) return;
        try {
            var problem = clients.select(reservation.first().language());
            battles.createMatch(reservation, problem);
            battles.releaseMatch(reservation.id());
        } catch (RuntimeException failure) {
            // The durable Redis reservation is retried by lease recovery after a dependency outage.
            log.warn("Match reservation deferred: {}", failure.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelay = 1500)
    public void deadlines() {
        if (!settings.enabled()) return;
        for (var battle : store.due()) {
            if (battle.state() == State.WAITING) {
                battles.resolve(battle.id(), null);
                continue;
            }
            try {
                battles.resolve(battle.id(), clients.snapshot(battle.id(), battle.deadline()));
            } catch (RuntimeException unavailable) {
                log.warn("Battle deadline reconciliation deferred: {}", unavailable.getClass().getSimpleName());
                battles.resolve(battle.id(), null);
            }
        }
    }
}

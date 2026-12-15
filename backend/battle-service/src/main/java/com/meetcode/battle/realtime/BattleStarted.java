package com.meetcode.battle.realtime;

import com.meetcode.battle.domain.Battles.Battle;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BattleStarted(int schemaVersion, String type, UUID battleId, String problemId, long problemVersion,
                            Instant deadline, List<UUID> participantIds) {
    public static BattleStarted from(Battle battle, List<UUID> participants) {
        return new BattleStarted(1, "battle.started.v1", battle.id(), battle.problem().id(), battle.problem().version(),
                battle.deadline(), List.copyOf(participants));
    }
}

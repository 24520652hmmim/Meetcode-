package com.meetcode.battle.domain;

import com.meetcode.common.BattleContract.Problem;
import com.meetcode.common.BattleContract.PublicExample;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Battles {
    private Battles() {}

    public enum State { WAITING, ACTIVE, FINISHED, CANCELLED }
    public enum Language { PYTHON, CPP, JAVA }
    public enum Reason { ACCEPTED, DRAW, FORFEIT, ROOM_EXPIRED, ROOM_CANCELLED, UNRESOLVED }

    public record Battle(UUID id, State state, Language language, Problem problem, Instant createdAt,
                         Instant expiresAt, Instant deadline, Instant finishedAt) {}

    public record Result(UUID winnerId, UUID winnerSubmissionId, Reason reason, Instant decidedAt) {}
    public record ProblemView(String id, long version, String title, String statement, String constraints,
                              int timeLimitMs, int memoryLimitMb, List<String> languages, String difficulty,
                              List<String> skillIds, List<PublicExample> examples) {}
    public record View(UUID id, State state, Language language, ProblemView problem, List<UUID> participantIds,
                       Instant createdAt, Instant expiresAt, Instant deadline, Instant finishedAt, Result result) {}
    public record PrivateRoom(View battle, String invitation) {
        @Override public String toString() { return "PrivateRoom[invitation redacted]"; }
    }
}

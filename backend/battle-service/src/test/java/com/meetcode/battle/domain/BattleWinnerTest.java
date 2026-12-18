package com.meetcode.battle.domain;

import com.meetcode.battle.domain.Battles.Reason;
import com.meetcode.common.BattleContract.Job;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BattleWinnerTest {
    private final UUID battle = UUID.randomUUID();
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();
    private final Instant accepted = Instant.parse("2026-01-01T00:00:00Z");
    private final Instant now = accepted.plusSeconds(60);

    @Test void fasterAcceptedSubmissionWinsEvenWhenSubmittedLater() {
        Job earlier = job(1, first, "ACCEPTED", accepted, 100L, 2000L);
        Job later = job(2, second, "ACCEPTED", accepted.plusMillis(1), 80L, 4000L);
        assertWinner(List.of(earlier, later), second);
        assertWinner(List.of(later, earlier), second);
    }

    @Test void sameRuntimeUsesServerAcceptanceTimeBeforeMemory() {
        Job earlier = job(1, first, "ACCEPTED", accepted, 80L, 4000L);
        Job later = job(2, second, "ACCEPTED", accepted.plusMillis(1), 80L, 2000L);
        assertWinner(List.of(later, earlier), first);
    }

    @Test void sameRuntimeAndAcceptanceTimeUseMemoryAndExactTieDraws() {
        Job higherMemory = job(1, first, "ACCEPTED", accepted, 80L, 4000L);
        Job lowerMemory = job(2, second, "ACCEPTED", accepted, 80L, 2000L);
        assertWinner(List.of(higherMemory, lowerMemory), second);

        Job tied = job(3, first, "ACCEPTED", accepted, 80L, 2000L);
        assertThat(BattleWinner.decide(List.of(lowerMemory, tied), now, now)).get()
                .extracting(result -> result.reason()).isEqualTo(Reason.DRAW);
    }

    @Test void laterPendingSubmissionCanStillWinAndBlocksSettlement() {
        Job earlier = job(1, first, "ACCEPTED", accepted, 100L, 2000L);
        Job pending = job(2, second, "RUNNING", accepted.plusMillis(1), null, null);
        assertThat(BattleWinner.decide(List.of(earlier, pending), now, now.plusSeconds(60))).isEmpty();
        assertThat(BattleWinner.decide(List.of(earlier, pending), now, now))
                .get().extracting(result -> result.reason()).isEqualTo(Reason.UNRESOLVED);
    }

    @Test void missingMetricsWhenNeededLeaveTheResultUnresolved() {
        Job measured = job(1, first, "ACCEPTED", accepted, 80L, 2000L);
        Job missingRuntime = job(2, second, "ACCEPTED", accepted, null, 1000L);
        assertThat(BattleWinner.decide(List.of(measured, missingRuntime), now, now.plusSeconds(60))).isEmpty();
        Job missingMemory = job(3, second, "ACCEPTED", accepted, 80L, null);
        assertThat(BattleWinner.decide(List.of(measured, missingMemory), now, now)).get()
                .extracting(result -> result.reason()).isEqualTo(Reason.UNRESOLVED);
        Job slower = job(4, second, "ACCEPTED", accepted, 90L, null);
        assertWinner(List.of(measured, slower), first);
    }

    @Test void settledFailuresDraw() {
        Job failed = job(1, first, "SYSTEM_ERROR", accepted, null, null);
        assertThat(BattleWinner.decide(List.of(failed), now, now)).get()
                .extracting(result -> result.reason()).isEqualTo(Reason.DRAW);
    }

    private void assertWinner(List<Job> jobs, UUID user) {
        assertThat(BattleWinner.decide(jobs, now, now)).get().extracting(result -> result.winnerId()).isEqualTo(user);
    }

    private Job job(long id, UUID user, String status, Instant time, Long runtime, Long memory) {
        return new Job(new UUID(0, id), battle, user, "problem", 3, status, time, runtime, memory);
    }
}

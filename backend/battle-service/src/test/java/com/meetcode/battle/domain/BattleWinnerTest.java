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

    @Test void laterAcceptedResultCannotBeatAnEarlierPendingSubmission() {
        Job earlierPending = job(1, first, "RUNNING", accepted);
        Job laterWinner = job(2, second, "ACCEPTED", accepted.plusMillis(1));
        assertThat(BattleWinner.decide(List.of(laterWinner, earlierPending), now, now.plusSeconds(60))).isEmpty();
        Job earlierWinner = job(1, first, "ACCEPTED", accepted);
        assertThat(BattleWinner.decide(List.of(laterWinner, earlierWinner), now, now.plusSeconds(60)))
                .get().extracting(result -> result.winnerId()).isEqualTo(first);
        Job earlierFailed = job(1, first, "WRONG_ANSWER", accepted);
        assertThat(BattleWinner.decide(List.of(laterWinner, earlierFailed), now, now.plusSeconds(60)))
                .get().extracting(result -> result.winnerId()).isEqualTo(second);
    }

    @Test void simultaneousAcceptanceUsesSubmissionIdAndIgnoresLaterPending() {
        assertThat(BattleWinner.decide(List.of(job(3, second, "PENDING", accepted),
                        job(2, second, "ACCEPTED", accepted), job(1, first, "ACCEPTED", accepted)),
                now, now.plusSeconds(60))).get().extracting(result -> result.winnerId()).isEqualTo(first);
    }

    @Test void settledFailuresDrawAndUnresolvedEarlierWorkCancels() {
        assertThat(BattleWinner.decide(List.of(job(1, first, "SYSTEM_ERROR", accepted)), now, now))
                .get().extracting(result -> result.reason()).isEqualTo(Reason.DRAW);
        assertThat(BattleWinner.decide(List.of(job(1, first, "PENDING", accepted)), now, now))
                .get().extracting(result -> result.reason()).isEqualTo(Reason.UNRESOLVED);
    }

    private Job job(long id, UUID user, String status, Instant time) {
        return new Job(new UUID(0, id), battle, user, "problem", 3, status, time);
    }
}

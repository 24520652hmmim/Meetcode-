package com.meetcode.battle.domain;

import com.meetcode.battle.domain.Battles.Reason;
import com.meetcode.battle.domain.Battles.Result;
import com.meetcode.common.BattleContract.Job;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class BattleWinner {
    private static final Set<String> PENDING = Set.of("PENDING", "QUEUED", "RUNNING");
    private static final Comparator<Long> METRIC_ORDER = Comparator.nullsLast(Comparator.naturalOrder());
    private static final Comparator<Job> RUNTIME_AND_SUBMISSION = Comparator.comparing(Job::executionTimeMs, METRIC_ORDER)
            .thenComparing(Job::submittedAt);
    private static final Comparator<Job> RANK = RUNTIME_AND_SUBMISSION.thenComparing(Job::memoryUsedKb, METRIC_ORDER);

    private BattleWinner() {}

    public static Optional<Result> decide(List<Job> jobs, Instant now, Instant settlementDeadline) {
        if (jobs.stream().anyMatch(job -> PENDING.contains(job.status()))) {
            return unresolved(now, settlementDeadline);
        }

        var ranked = jobs.stream().filter(job -> "ACCEPTED".equals(job.status()))
                .sorted(RANK.thenComparing(Job::id)).toList();
        if (ranked.isEmpty()) return Optional.of(new Result(null, null, Reason.DRAW, now));

        Job best = ranked.getFirst();
        boolean hasRival = ranked.stream().anyMatch(job -> !job.userId().equals(best.userId()));
        if (hasRival && ranked.stream().anyMatch(job -> job.executionTimeMs() == null)) {
            return unresolved(now, settlementDeadline);
        }

        var contenders = ranked.stream().filter(job -> RUNTIME_AND_SUBMISSION.compare(job, best) == 0).toList();
        boolean memoryCanDecide = contenders.stream().anyMatch(job -> !job.userId().equals(best.userId()));
        if (memoryCanDecide && contenders.stream().anyMatch(job -> job.memoryUsedKb() == null)) {
            return unresolved(now, settlementDeadline);
        }
        if (contenders.stream().anyMatch(job -> !job.userId().equals(best.userId()) && RANK.compare(job, best) == 0)) {
            return Optional.of(new Result(null, null, Reason.DRAW, now));
        }
        return Optional.of(new Result(best.userId(), best.id(), Reason.ACCEPTED, now));
    }

    private static Optional<Result> unresolved(Instant now, Instant settlementDeadline) {
        return now.isBefore(settlementDeadline)
                ? Optional.empty() : Optional.of(new Result(null, null, Reason.UNRESOLVED, now));
    }
}

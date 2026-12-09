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
    private static final Comparator<Job> ORDER = Comparator.comparing(Job::submittedAt)
            .thenComparing(job -> job.id().toString());

    private BattleWinner() {}

    public static Optional<Result> decide(List<Job> jobs, Instant now, Instant settlementDeadline) {
        for (Job job : jobs.stream().sorted(ORDER).toList()) {
            if (PENDING.contains(job.status())) {
                return now.isBefore(settlementDeadline)
                        ? Optional.empty() : Optional.of(new Result(null, null, Reason.UNRESOLVED, now));
            }
            if ("ACCEPTED".equals(job.status()))
                return Optional.of(new Result(job.userId(), job.id(), Reason.ACCEPTED, now));
        }
        return Optional.of(new Result(null, null, Reason.DRAW, now));
    }
}

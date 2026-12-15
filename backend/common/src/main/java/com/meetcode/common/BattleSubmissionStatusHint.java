package com.meetcode.common;

import java.util.Set;
import java.util.UUID;

/** Internal wake-up event. Battle Service reads the current status from Submission Service. */
public record BattleSubmissionStatusHint(int schemaVersion, UUID eventId, UUID submissionId) {
    public static final String PENDING = "battle.submission.pending.v1";
    public static final String QUEUED = "battle.submission.queued.v1";
    public static final String RUNNING = "battle.submission.running.v1";
    public static final String COMPLETED = "battle.submission.completed.v1";
    public static final Set<String> ROUTES = Set.of(PENDING, QUEUED, RUNNING, COMPLETED);
}

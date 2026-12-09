package com.meetcode.submission.service;

import com.meetcode.submission.config.QueueReliabilitySettings;
import com.meetcode.submission.exception.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class EvaluationRecovery {
    // Re-arm the existing event. Its ID, correlation ID, job body and attempt stay unchanged.
    private static final String REARM = """
            UPDATE app.outbox_events event
            SET status='NEW', attempt_count=0, next_attempt_at=clock_timestamp(),
                published_at=NULL, last_error=NULL, replay_count=event.replay_count+1,
                last_replayed_at=clock_timestamp(), last_replayed_by=?
            FROM (
                SELECT o.event_id
                FROM app.outbox_events o JOIN app.submissions s ON s.id=o.aggregate_id
                WHERE o.event_type='submission.requested.v1' AND o.replay_count < ?
                  AND o.status IN ('PUBLISHED','FAILED')
                  AND GREATEST(s.updated_at, o.published_at, o.last_replayed_at, o.next_attempt_at)
                      < clock_timestamp() - make_interval(secs=>?)
                  AND %s
                ORDER BY s.updated_at, s.id
                LIMIT ?
                FOR UPDATE OF o SKIP LOCKED
            ) eligible
            WHERE event.event_id=eligible.event_id
            """;
    private final JdbcTemplate jdbc;
    private final QueueReliabilitySettings settings;
    private final MeterRegistry meters;

    public EvaluationRecovery(JdbcTemplate jdbc, QueueReliabilitySettings settings, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.meters = meters;
        meters.gauge("meetcode.submission.evaluation.stale", this, recovery ->
                jdbc.queryForObject("""
                        SELECT count(*) FROM app.submissions WHERE status='RUNNING'
                        AND updated_at < clock_timestamp() - make_interval(secs=>?)
                        """, Long.class, recovery.settings.staleSeconds()));
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional(timeout = 10)
    public void reconcile() {
        if (!settings.automaticRecovery()) return;
        int recovered = jdbc.update(REARM.formatted("""
                (s.status='RUNNING' OR (s.status IN ('PENDING','QUEUED') AND o.status='FAILED'))
                """),
                null, settings.maxReplays(), settings.staleSeconds(), 5);
        meters.counter("meetcode.submission.evaluation.replay", "mode", "automatic").increment(recovered);
    }

    @Transactional(timeout = 10)
    public void replay(UUID submission, UUID attempt, UUID operator) {
        if (!settings.operatorReplay()) throw new ApiException(404, "NOT_FOUND", "Resource not found");
        int recovered = jdbc.update(REARM.formatted("""
                s.status IN ('PENDING','QUEUED','RUNNING') AND s.id=? AND s.attempt_id=?
                """), operator, settings.maxReplays(), settings.staleSeconds(), submission, attempt, 1);
        if (recovered != 1) {
            throw new ApiException(409, "EVALUATION_REPLAY_UNAVAILABLE", "Evaluation request is not eligible for replay");
        }
        meters.counter("meetcode.submission.evaluation.replay", "mode", "operator").increment();
    }
}

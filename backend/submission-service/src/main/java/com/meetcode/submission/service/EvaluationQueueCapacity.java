package com.meetcode.submission.service;

import com.meetcode.submission.config.QueueReliabilitySettings;
import com.meetcode.submission.exception.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class EvaluationQueueCapacity {
    private final JdbcTemplate jdbc;
    private final QueueReliabilitySettings settings;
    private final MeterRegistry meters;

    public EvaluationQueueCapacity(JdbcTemplate jdbc, QueueReliabilitySettings settings, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.meters = meters;
        meters.gauge("meetcode.submission.evaluation.outstanding", this, queue -> queue.snapshot().outstanding());
        meters.gauge("meetcode.submission.evaluation.oldest.waiting.seconds", this, queue -> queue.snapshot().oldestWaitingSeconds());
    }

    public void requireCapacity() {
        var current = snapshot();
        if (current.outstanding() >= settings.maxOutstanding()
                || current.oldestWaitingSeconds() >= settings.maxWaitingAgeSeconds()) {
            meters.counter("meetcode.submission.evaluation.admission.rejected").increment();
            throw new ApiException(503, "SUBMISSION_CAPACITY_EXCEEDED", "Evaluation backlog capacity exceeded");
        }
    }

    private QueueSnapshot snapshot() {
        return jdbc.queryForObject("""
                SELECT count(*), COALESCE(GREATEST(0, EXTRACT(EPOCH FROM
                    clock_timestamp() - min(submitted_at) FILTER (WHERE status IN ('PENDING','QUEUED')))),0)::bigint
                FROM (
                    SELECT status, submitted_at FROM app.submissions
                    WHERE status IN ('PENDING','QUEUED','RUNNING')
                    ORDER BY submitted_at, id LIMIT ?
                ) bounded
                """, (row, ignored) -> new QueueSnapshot(row.getLong(1), row.getLong(2)), settings.maxOutstanding());
    }

    private record QueueSnapshot(long outstanding, long oldestWaitingSeconds) {}
}

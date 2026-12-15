package com.meetcode.submission.service;

import com.meetcode.common.BattleContract.Job;
import com.meetcode.common.BattleContract.Snapshot;
import com.meetcode.submission.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class BattleSubmissionLedger {
    private static final int ATTEMPT_LIMIT = 200;
    private static final String SELECT_JOBS = """
            SELECT s.id,s.battle_id,s.user_id,s.problem_id,s.problem_version,s.status,s.submitted_at,
                   result.execution_time_ms,result.memory_used_kb
            FROM app.submissions s
            LEFT JOIN app.submission_results result ON result.submission_id=s.id AND result.attempt_id=s.attempt_id
            """;
    private static final RowMapper<Job> JOB = (row, ignored) -> new Job(row.getObject("id", UUID.class),
            row.getObject("battle_id", UUID.class), row.getObject("user_id", UUID.class), row.getString("problem_id"),
            row.getLong("problem_version"), row.getString("status"), row.getTimestamp("submitted_at").toInstant(),
            row.getObject("execution_time_ms", Long.class), row.getObject("memory_used_kb", Long.class));

    private final JdbcTemplate sql;
    public BattleSubmissionLedger(JdbcTemplate sql) { this.sql = sql; }

    // Called inside the same transaction that inserts the submission and outbox row.
    public Instant acceptanceTime(UUID battle, Instant deadline) {
        lock(battle);
        var now = now();
        if (!now.isBefore(deadline) || Boolean.TRUE.equals(sql.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM app.battle_acceptance_seals WHERE battle_id=?)", Boolean.class, battle)))
            throw new ApiException(409, "BATTLE_NOT_ACTIVE", "Battle is closed for submissions");
        int existing = sql.queryForObject("SELECT count(*) FROM app.submissions WHERE battle_id=?", Integer.class, battle);
        if (existing >= ATTEMPT_LIMIT)
            throw new ApiException(429, "BATTLE_SUBMISSION_LIMIT", "Battle submission limit reached");
        return now;
    }

    // The same transaction lock is a barrier against submissions concurrently being committed.
    @Transactional(timeout = 5)
    public Snapshot snapshot(UUID battle, Instant deadline) {
        sql.execute("SET LOCAL lock_timeout = '2s'");
        lock(battle);
        Instant cutoff = deadline.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Instant observed = now();
        if (observed.isBefore(cutoff)) return new Snapshot(false, java.util.List.of());
        sql.update("INSERT INTO app.battle_acceptance_seals(battle_id,deadline,sealed_at) VALUES(?,?,?) ON CONFLICT DO NOTHING",
                battle, Timestamp.from(cutoff), Timestamp.from(observed));
        Instant stored = sql.queryForObject("SELECT deadline FROM app.battle_acceptance_seals WHERE battle_id=?",
                Timestamp.class, battle).toInstant();
        if (!stored.equals(cutoff))
            throw new ApiException(409, "BATTLE_SNAPSHOT_CONFLICT", "Battle deadline differs from the original snapshot");
        return new Snapshot(true, sql.query(SELECT_JOBS + """
                WHERE s.battle_id=? AND s.submitted_at<?
                ORDER BY s.submitted_at,s.id LIMIT ?
                """, JOB, battle, Timestamp.from(stored), ATTEMPT_LIMIT));
    }

    public Optional<Job> job(UUID id) {
        return sql.query(SELECT_JOBS + "WHERE s.id=? AND s.battle_id IS NOT NULL",
                JOB, id).stream().findFirst();
    }

    private Instant now() { return sql.queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant(); }
    private void lock(UUID id) {
        sql.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", "battle-submissions:" + id);
    }
}

package com.meetcode.recommendation.service;

import com.meetcode.recommendation.domain.Recommendations.Counts;
import com.meetcode.recommendation.domain.Recommendations.Graded;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Repository
public class SkillEvidence {
    private final JdbcTemplate sql;

    public SkillEvidence(JdbcTemplate sql) { this.sql = sql; }

    long lockProfile(UUID user) {
        sql.update("INSERT INTO app.skill_profile_version(user_id) VALUES(?) ON CONFLICT DO NOTHING", user);
        return sql.queryForObject("SELECT version FROM app.skill_profile_version WHERE user_id=? FOR UPDATE", Long.class, user);
    }

    long version(UUID user) {
        return sql.queryForObject("SELECT coalesce((SELECT version FROM app.skill_profile_version WHERE user_id=?),0)", Long.class, user);
    }

    @Transactional(timeout = 10)
    public boolean record(Graded event, String hash) {
        lockProfile(event.userId());
        int inserted = sql.update("""
                INSERT INTO app.graded_submission_inbox(event_id,submission_id,user_id,problem_id,problem_version,
                    verdict,difficulty,skill_ids,submitted_at,graded_at,payload_hash)
                VALUES(?,?,?,?,?,?,?,string_to_array(?,','),?,?,?) ON CONFLICT DO NOTHING
                """, event.eventId(), event.submissionId(), event.userId(), event.problemId(), event.problemVersion(),
                event.verdict().name(), event.difficulty().name(), String.join(",", event.skillIds()),
                Timestamp.from(event.submittedAt()), Timestamp.from(event.gradedAt()), hash);
        if (inserted == 0) {
            var identities = sql.query("""
                    SELECT submission_id,payload_hash FROM app.graded_submission_inbox WHERE event_id=? OR submission_id=?
                    """, (row, index) -> event.submissionId().equals(row.getObject(1, UUID.class)) && hash.equals(row.getString(2)),
                    event.eventId(), event.submissionId());
            if (identities.size() != 1 || !identities.getFirst())
                throw new AmqpRejectAndDontRequeueException("Conflicting graded event identity", true, null);
            return false;
        }
        rebuild(event.userId(), event.problemId());
        sql.update("UPDATE app.skill_profile_version SET version=version+1 WHERE user_id=?", event.userId());
        return true;
    }

    private void rebuild(UUID user, UUID problem) {
        sql.update("""
                INSERT INTO app.user_problem_progress(user_id,problem_id,first_attempt_at,last_attempt_at,first_accepted_at,attempts,accepted_attempts)
                SELECT user_id,problem_id,min(submitted_at),max(submitted_at),min(submitted_at) FILTER(WHERE verdict='ACCEPTED'),
                    count(*),count(*) FILTER(WHERE verdict='ACCEPTED')
                FROM app.graded_submission_inbox WHERE user_id=? AND problem_id=? GROUP BY user_id,problem_id
                ON CONFLICT(user_id,problem_id) DO UPDATE SET first_attempt_at=excluded.first_attempt_at,
                    last_attempt_at=excluded.last_attempt_at,first_accepted_at=excluded.first_accepted_at,
                    attempts=excluded.attempts,accepted_attempts=excluded.accepted_attempts
                """, user, problem);
        sql.update("DELETE FROM app.user_skill_evidence WHERE user_id=? AND problem_id=?", user, problem);
        sql.update("""
                WITH grades AS (
                    SELECT * FROM app.graded_submission_inbox WHERE user_id=? AND problem_id=?
                ), first_solve AS (
                    SELECT submitted_at,difficulty,skill_ids FROM grades WHERE verdict='ACCEPTED'
                    ORDER BY submitted_at,submission_id LIMIT 1
                )
                INSERT INTO app.user_skill_evidence(user_id,problem_id,skill_id,first_accepted_at,first_solve_difficulty,
                    attempts,accepted_attempts,last_activity_at)
                SELECT g.user_id,g.problem_id,s.skill_id,min(f.submitted_at),min(f.difficulty),count(*),
                    count(*) FILTER(WHERE g.verdict='ACCEPTED'),max(g.submitted_at)
                FROM grades g CROSS JOIN LATERAL unnest(g.skill_ids) AS s(skill_id)
                LEFT JOIN first_solve f ON s.skill_id=ANY(f.skill_ids)
                GROUP BY g.user_id,g.problem_id,s.skill_id
                """, user, problem);
    }

    List<Counts> counts(UUID user) {
        return sql.query("""
                SELECT skill_id,count(*),count(first_accepted_at),count(*) FILTER(WHERE first_solve_difficulty='EASY'),
                    count(*) FILTER(WHERE first_solve_difficulty='MEDIUM'),count(*) FILTER(WHERE first_solve_difficulty='HARD'),
                    sum(attempts)::bigint,sum(accepted_attempts)::bigint,max(last_activity_at)
                FROM app.user_skill_evidence WHERE user_id=? GROUP BY skill_id ORDER BY skill_id
                """, (row, index) -> new Counts(row.getString(1), row.getLong(2), row.getLong(3), row.getLong(4), row.getLong(5),
                row.getLong(6), row.getLong(7), row.getLong(8), row.getTimestamp(9).toInstant()), user);
    }

    List<UUID> unsolved(UUID user, List<UUID> candidates) {
        if (candidates.isEmpty()) return List.of();
        String ids = String.join(",", candidates.stream().map(UUID::toString).toList());
        return sql.query("""
                SELECT candidate.id FROM unnest(string_to_array(?,',')::uuid[]) candidate(id)
                WHERE NOT EXISTS (SELECT 1 FROM app.user_problem_progress p
                    WHERE p.user_id=? AND p.problem_id=candidate.id AND p.first_accepted_at IS NOT NULL)
                """, (row, index) -> row.getObject(1, UUID.class), ids, user);
    }
}

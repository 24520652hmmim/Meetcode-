package com.meetcode.recommendation.service;

import com.meetcode.recommendation.config.RecommendationSettings;
import com.meetcode.recommendation.domain.Recommendations.*;
import com.meetcode.recommendation.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.meetcode.recommendation.domain.Recommendations.ALGORITHM;

@Repository
public class RecommendationRuns {
    private static final RowMapper<Run> RUN = (row, index) -> new Run(row.getObject("id", UUID.class),
            row.getObject("user_id", UUID.class), row.getLong("profile_version"), row.getInt("algorithm_version"),
            List.of((String[]) row.getArray("goals").getArray()), value(Difficulty.class, row.getString("difficulty")),
            State.valueOf(row.getString("status")), value(Source.class, row.getString("source")), row.getString("model"),
            row.getString("catalog_version"), instant(row, "created_at"), instant(row, "generated_at"),
            instant(row, "expires_at"), row.getObject("lease_token", UUID.class), row.getString("failure_code"));

    private final JdbcTemplate sql;
    private final SkillEvidence evidence;
    private final RecommendationSettings settings;

    public RecommendationRuns(JdbcTemplate sql, SkillEvidence evidence, RecommendationSettings settings) {
        this.sql = sql;
        this.evidence = evidence;
        this.settings = settings;
    }

    @Transactional(timeout = 5)
    public Run request(UUID user, List<String> goals, Difficulty difficulty) {
        long version = evidence.lockProfile(user);
        var active = select("user_id=? AND status IN ('PENDING','RUNNING')", user);
        if (active.isPresent()) return active.get();
        var recent = select("""
                user_id=? AND profile_version=? AND algorithm_version=? AND status='READY'
                AND goals=coalesce(string_to_array(?,','),ARRAY[]::text[]) AND difficulty IS NOT DISTINCT FROM ?
                AND generated_at >= clock_timestamp()-interval '30 seconds' AND expires_at>clock_timestamp()
                """, user, version, ALGORITHM, String.join(",", goals), difficulty == null ? null : difficulty.name());
        if (recent.isPresent()) return recent.get();
        long count = sql.queryForObject("SELECT count(*) FROM app.recommendation_runs WHERE user_id=? AND created_at>=clock_timestamp()-interval '24 hours'",
                Long.class, user);
        if (count >= settings.refreshesPerDay())
            throw new ApiException(429, "RECOMMENDATION_REFRESH_LIMIT", "Recommendation refresh limit reached");
        UUID id = UUID.randomUUID();
        return sql.queryForObject("""
                INSERT INTO app.recommendation_runs(id,user_id,profile_version,algorithm_version,goals,difficulty,status,available_at)
                VALUES(?,?,?,?,coalesce(string_to_array(?,','),ARRAY[]::text[]),?,'PENDING',clock_timestamp()+interval '2 seconds') RETURNING *
                """, RUN, id, user, version, ALGORITHM, String.join(",", goals), difficulty == null ? null : difficulty.name());
    }

    Optional<Run> latest(UUID user) { return select("user_id=?", user); }
    Optional<Run> latestReady(UUID user) {
        return select("user_id=? AND status='READY' AND expires_at>clock_timestamp()", user);
    }
    public Optional<Run> own(UUID user, UUID run) { return select("user_id=? AND id=?", user, run); }

    public RunStatus view(Run run) {
        State state = run.status();
        if (state == State.READY && (run.profileVersion() != evidence.version(run.user()) || run.algorithm() != ALGORITHM
                || !Boolean.TRUE.equals(sql.queryForObject("SELECT expires_at>clock_timestamp() FROM app.recommendation_runs WHERE id=?",
                        Boolean.class, run.id())))) state = State.STALE;
        return new RunStatus(run.id(), state, run.profileVersion(), run.createdAt(), run.failureCode());
    }

    private Optional<Run> select(String filter, Object... args) {
        return sql.query("SELECT * FROM app.recommendation_runs WHERE " + filter + " ORDER BY created_at DESC,id DESC LIMIT 1", RUN, args)
                .stream().findFirst();
    }

    Optional<Run> claim() {
        sql.update("""
                UPDATE app.recommendation_runs SET status='FAILED',failure_code='LEASE_EXHAUSTED',lease_until=NULL,lease_token=NULL
                WHERE id IN (SELECT id FROM app.recommendation_runs WHERE status='RUNNING' AND lease_until<clock_timestamp()
                    AND attempts>=3 ORDER BY lease_until LIMIT 50 FOR UPDATE SKIP LOCKED)
                """);
        return sql.query("""
                UPDATE app.recommendation_runs SET status='RUNNING',lease_until=clock_timestamp()+interval '60 seconds',
                    lease_token=?,attempts=attempts+1
                WHERE id=(SELECT id FROM app.recommendation_runs WHERE attempts<3 AND
                    ((status='PENDING' AND available_at<=clock_timestamp()) OR (status='RUNNING' AND lease_until<clock_timestamp()))
                    ORDER BY available_at,created_at,id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING *
                """, RUN, UUID.randomUUID()).stream().findFirst();
    }

    @Transactional(timeout = 5)
    public void finish(Run run, List<Choice> choices, String catalog, Source source, String model) {
        long version = evidence.lockProfile(run.user());
        if (version != run.profileVersion() || run.algorithm() != ALGORITHM) {
            terminate(run, State.STALE, null);
            return;
        }
        int updated = sql.update("""
                UPDATE app.recommendation_runs SET status='READY',generated_at=clock_timestamp(),expires_at=clock_timestamp()+interval '24 hours',
                    catalog_version=?,source=?,model=?,lease_until=NULL,lease_token=NULL
                WHERE id=? AND status='RUNNING' AND lease_token=? AND lease_until>clock_timestamp()
                """, catalog, source.name(), model, run.id(), run.lease());
        if (updated == 0 || choices.isEmpty()) return;
        var rows = new java.util.ArrayList<Object[]>();
        for (int index = 0; index < choices.size(); index++) {
            var item = choices.get(index);
            rows.add(new Object[]{run.id(), item.problemId(), index + 1, item.problemVersion(), item.skillId(), item.reason(), item.score()});
        }
        sql.batchUpdate("""
                INSERT INTO app.recommendation_items(run_id,problem_id,position,problem_version,skill_id,reason,score) VALUES(?,?,?,?,?,?,?)
                """, rows);
    }

    void terminate(Run run, State state, String failure) {
        sql.update("""
                UPDATE app.recommendation_runs SET status=?,failure_code=?,lease_until=NULL,lease_token=NULL
                WHERE id=? AND status='RUNNING' AND lease_token=? AND lease_until>clock_timestamp()
                """, state.name(), failure, run.id(), run.lease());
    }

    void retryCatalog(Run run) {
        sql.update("""
                UPDATE app.recommendation_runs SET status=CASE WHEN attempts>=3 THEN 'FAILED' ELSE 'PENDING' END,
                    failure_code=CASE WHEN attempts>=3 THEN 'CATALOG_UNAVAILABLE' END,
                    available_at=clock_timestamp()+make_interval(secs=>5*attempts),lease_until=NULL,lease_token=NULL
                WHERE id=? AND status='RUNNING' AND lease_token=? AND lease_until>clock_timestamp()
                """, run.id(), run.lease());
    }

    List<Choice> choices(Run run) {
        return sql.query("""
                SELECT i.problem_id,i.problem_version,i.skill_id,i.reason,i.score FROM app.recommendation_items i
                JOIN app.recommendation_runs r ON r.id=i.run_id WHERE r.user_id=? AND r.id=? ORDER BY i.position
                """, (row, index) -> new Choice(row.getObject(1, UUID.class), row.getLong(2), row.getString(3), row.getString(4),
                row.getDouble(5)), run.user(), run.id());
    }

    @Transactional(timeout = 5)
    public void feedback(UUID user, UUID event, UUID run, UUID problem, Action action) {
        evidence.lockProfile(user);
        if (!Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM app.recommendation_items i JOIN app.recommendation_runs r ON r.id=i.run_id
                    WHERE r.user_id=? AND i.run_id=? AND i.problem_id=?)
                """, Boolean.class, user, run, problem))) throw new ApiException(404, "RECOMMENDATION_NOT_FOUND", "Recommendation not found");
        var same = sql.query("""
                SELECT run_id=? AND problem_id=? AND action=? FROM app.recommendation_feedback WHERE user_id=? AND event_id=?
                """, (row, index) -> row.getBoolean(1), run, problem, action.name(), user, event);
        if (!same.isEmpty() && !same.getFirst()) throw new ApiException(409, "FEEDBACK_EVENT_CONFLICT", "Feedback event identity conflicts");
        sql.update("""
                INSERT INTO app.recommendation_feedback(user_id,event_id,run_id,problem_id,action) VALUES(?,?,?,?,?)
                ON CONFLICT DO NOTHING
                """, user, event, run, problem, action.name());
    }

    boolean reserveModelCall(LocalDate day) {
        int limit = settings.modelCallsPerDay();
        return limit > 0 && sql.update("""
                INSERT INTO app.recommendation_ai_budget(day,calls) VALUES(?,1)
                ON CONFLICT(day) DO UPDATE SET calls=recommendation_ai_budget.calls+1 WHERE recommendation_ai_budget.calls<?
                """, day, limit) == 1;
    }

    void usage(LocalDate day, int input, int output, long cost) {
        sql.update("""
                UPDATE app.recommendation_ai_budget SET input_tokens=input_tokens+?,output_tokens=output_tokens+?,
                    estimated_cost_micros=estimated_cost_micros+? WHERE day=?
                """, input, output, cost, day);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static <T extends Enum<T>> T value(Class<T> type, String value) {
        return value == null ? null : Enum.valueOf(type, value);
    }
}

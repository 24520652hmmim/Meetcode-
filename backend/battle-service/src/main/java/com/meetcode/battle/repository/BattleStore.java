package com.meetcode.battle.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.domain.Battles.*;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.common.BattleContract.*;
import com.meetcode.common.PageResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class BattleStore {
    private final JdbcTemplate sql;
    private final ObjectMapper mapper;

    public BattleStore(JdbcTemplate sql, ObjectMapper mapper) {
        this.sql = sql;
        this.mapper = mapper;
    }

    public Instant now() { return sql.queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant(); }

    public void lockUsers(UUID... users) {
        java.util.Arrays.stream(users).distinct().sorted().forEach(user -> advisory("battle:user:" + user));
    }

    public void lockMatch(UUID match) { advisory("battle:match:" + match); }

    private void advisory(String key) {
        sql.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", key);
    }

    public Optional<Battle> lookup(UUID id, boolean lock) {
        return sql.query("SELECT * FROM app.battles WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                this::mapBattle, id).stream().findFirst();
    }

    public Optional<Battle> invitation(String hash) {
        return sql.query("SELECT * FROM app.battles WHERE invitation_hash=? FOR UPDATE",
                this::mapBattle, hash).stream().findFirst();
    }

    public void insert(Battle battle, String invitationHash) {
        sql.update("""
                INSERT INTO app.battles(id,state,invitation_hash,language,problem,created_at,expires_at,deadline)
                VALUES (?,?,?,?,?::jsonb,?,?,?)
                """, battle.id(), battle.state().name(), invitationHash,
                battle.language() == null ? null : battle.language().name(), json(battle.problem()),
                timestamp(battle.createdAt()), timestamp(battle.expiresAt()), timestamp(battle.deadline()));
    }

    public void addPlayer(UUID battle, UUID user, int seat, Instant joined) {
        sql.update("INSERT INTO app.battle_participants(battle_id,user_id,seat,joined_at) VALUES(?,?,?,?)",
                battle, user, seat, timestamp(joined));
    }

    public List<UUID> players(UUID battle) {
        return sql.queryForList("SELECT user_id FROM app.battle_participants WHERE battle_id=? ORDER BY seat",
                UUID.class, battle);
    }

    public boolean isParticipant(UUID battle, UUID user) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM app.battle_participants WHERE battle_id=? AND user_id=?)
                """, Boolean.class, battle, user));
    }

    public Optional<UUID> activeBattle(UUID user) {
        return sql.queryForList("SELECT battle_id FROM app.battle_participants WHERE user_id=? AND released_at IS NULL",
                UUID.class, user).stream().findFirst();
    }

    public void activate(UUID battle, Instant deadline) {
        if (sql.update("UPDATE app.battles SET state='ACTIVE',deadline=? WHERE id=? AND state='WAITING'",
                timestamp(deadline), battle) != 1) throw new IllegalStateException("Battle activation lost");
    }

    public List<Battle> due() {
        return sql.query("""
                UPDATE app.battles SET next_check_at=clock_timestamp()+interval '10 seconds'
                WHERE id IN (SELECT id FROM app.battles WHERE next_check_at<=clock_timestamp() AND
                    ((state='WAITING' AND expires_at<=clock_timestamp())
                    OR (state='ACTIVE' AND deadline<=clock_timestamp()))
                    ORDER BY next_check_at,id LIMIT 8 FOR UPDATE SKIP LOCKED) RETURNING *
                """, this::mapBattle);
    }

    public View view(Battle battle) {
        return view(battle, battle.state() != State.WAITING);
    }

    private View view(Battle battle, boolean includeExamples) {
        var result = sql.query("SELECT * FROM app.battle_results WHERE battle_id=?", (row, ignored) ->
                new Result(row.getObject("winner_id", UUID.class), row.getObject("winner_submission_id", UUID.class),
                        Reason.valueOf(row.getString("reason")), instant(row,"decided_at")), battle.id())
                .stream().findFirst().orElse(null);
        var problem = battle.problem();
        return new View(battle.id(), battle.state(), battle.language(), new ProblemView(problem.id(), problem.version(), problem.title(),
                        problem.statement(), problem.constraints(), problem.timeLimitMs(), problem.memoryLimitMb(), problem.languages(),
                        problem.difficulty(), problem.skillIds(), includeExamples ? problem.examples() : null),
                players(battle.id()), battle.createdAt(), battle.expiresAt(), battle.deadline(), battle.finishedAt(), result);
    }

    public PageResponse<View> history(UUID user, int page, int size) {
        long total = sql.queryForObject("SELECT count(*) FROM app.battle_participants WHERE user_id=?", Long.class, user);
        var items = sql.query("""
                SELECT b.* FROM app.battle_participants p JOIN app.battles b ON b.id=p.battle_id
                WHERE p.user_id=? ORDER BY p.joined_at DESC,p.battle_id DESC LIMIT ? OFFSET ?
                """, this::mapBattle, user, size, (long)page * size).stream().map(battle -> view(battle, false)).toList();
        return PageResponse.of(items, page, size, total);
    }

    public boolean recordGraded(UUID eventId, String payloadHash) {
        int inserted = sql.update("INSERT INTO app.battle_inbox(event_id,payload_hash) VALUES(?,?) ON CONFLICT DO NOTHING",
                eventId, payloadHash);
        if (inserted == 1) return true;
        String old = sql.queryForObject("SELECT payload_hash FROM app.battle_inbox WHERE event_id=?", String.class, eventId);
        if (!payloadHash.equals(old)) throw new ApiException(409, "BATTLE_EVENT_CONFLICT", "Graded event identity conflicts");
        return false;
    }

    public void saveJob(Job job) {
        sql.update("""
                INSERT INTO app.battle_submissions(submission_id,battle_id,user_id,submitted_at,status)
                VALUES(?,?,?,?,?) ON CONFLICT(submission_id) DO UPDATE SET status=EXCLUDED.status
                WHERE app.battle_submissions.status IN ('PENDING','QUEUED','RUNNING')
                """, job.id(), job.battleId(), job.userId(), timestamp(job.submittedAt()), job.status());
    }

    public void finalizeBattle(Battle battle, State next, Result result) {
        if (sql.update("UPDATE app.battles SET state=?,finished_at=? WHERE id=? AND state=?",
                next.name(), timestamp(result.decidedAt()), battle.id(), battle.state().name()) != 1)
            throw new IllegalStateException("Battle was already finalized");
        sql.update("""
                INSERT INTO app.battle_results(battle_id,winner_id,winner_submission_id,reason,decided_at)
                VALUES(?,?,?,?,?)
                """, battle.id(), result.winnerId(), result.winnerSubmissionId(), result.reason().name(), timestamp(result.decidedAt()));
        sql.update("UPDATE app.battle_participants SET released_at=? WHERE battle_id=?",
                timestamp(result.decidedAt()), battle.id());
        UUID event = UUID.randomUUID();
        String requestId = org.slf4j.MDC.get("requestId");
        UUID correlation = requestId == null ? event : com.meetcode.common.CorrelationIds.resolve(requestId);
        sql.update("INSERT INTO app.battle_outbox(event_id,battle_id,correlation_id,payload) VALUES (?,?,?,?::jsonb)",
                event, battle.id(), correlation,
                json(new Finalized(1, event, battle.id(), next, result.winnerId(), result.reason(), result.decidedAt(),
                        players(battle.id()))));
    }

    private Battle mapBattle(ResultSet row, int index) throws SQLException {
        try {
            String language = row.getString("language");
            return new Battle(row.getObject("id", UUID.class), State.valueOf(row.getString("state")),
                    language == null ? null : Language.valueOf(language), mapper.readValue(row.getString("problem"), Problem.class),
                    instant(row,"created_at"), instant(row,"expires_at"), instant(row,"deadline"), instant(row,"finished_at"));
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("Invalid stored battle problem");
        }
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) { return value == null ? null : Timestamp.from(value); }

    private String json(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException invalid) { throw new IllegalStateException("Could not encode battle record"); }
    }

    private record Finalized(int schemaVersion, UUID eventId, UUID battleId, State state, UUID winnerId,
                             Reason reason, Instant finishedAt, List<UUID> participantIds) {}
}

package com.meetcode.user.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Service
public class BattleRatingService {
    public record Result(UUID eventId, UUID battleId, UUID first, UUID second, UUID winner, String reason, Instant finishedAt) {}

    private record Player(UUID id, int rating) {}

    private final JdbcTemplate sql;

    public BattleRatingService(JdbcTemplate sql) { this.sql = sql; }

    @Transactional(timeout = 10)
    public void apply(Result result) {
        sql.execute("SET LOCAL lock_timeout = '3s'");
        int claimed = sql.update("""
                INSERT INTO app.processed_rating_battles(battle_id,event_id,first_user_id,second_user_id,winner_id,reason,finished_at)
                VALUES (?,?,?,?,?,?,?) ON CONFLICT(battle_id) DO NOTHING
                """, result.battleId(), result.eventId(), result.first(), result.second(), result.winner(), result.reason(),
                Timestamp.from(result.finishedAt()));
        if (claimed == 0) {
            boolean same = Boolean.TRUE.equals(sql.queryForObject("""
                    SELECT first_user_id=? AND second_user_id=? AND winner_id IS NOT DISTINCT FROM CAST(? AS uuid)
                        AND reason=? AND finished_at=? FROM app.processed_rating_battles WHERE battle_id=?
                    """, Boolean.class, result.first(), result.second(), result.winner(), result.reason(),
                    Timestamp.from(result.finishedAt()), result.battleId()));
            if (!same) throw new IllegalArgumentException("Conflicting battle result");
            return;
        }

        var players = sql.query("""
                SELECT id,rating FROM app.users WHERE id IN (?,?) ORDER BY id FOR UPDATE
                """, (row, index) -> new Player(row.getObject("id", UUID.class), row.getInt("rating")),
                result.first(), result.second());
        if (players.size() != 2) throw new IllegalArgumentException("Battle participant does not exist");

        Player first = players.getFirst();
        Player second = players.getLast();
        var outcome = result.winner() == null ? EloCalculator.Outcome.DRAW
                : result.winner().equals(first.id()) ? EloCalculator.Outcome.WIN : EloCalculator.Outcome.LOSS;
        var ratings = EloCalculator.calculate(first.rating(), second.rating(), outcome);
        write(first, ratings.first(), result.battleId());
        write(second, ratings.second(), result.battleId());
    }

    private void write(Player player, int rating, UUID battle) {
        sql.update("UPDATE app.users SET rating=?,version=version+1,updated_at=clock_timestamp() WHERE id=?", rating, player.id());
        sql.update("""
                INSERT INTO app.rating_histories(id,user_id,battle_id,old_rating,new_rating,created_at)
                VALUES (?,?,?,?,?,clock_timestamp())
                """, UUID.randomUUID(), player.id(), battle, player.rating(), rating);
        sql.update("""
                INSERT INTO app.leaderboard_changes(user_id) VALUES (?)
                ON CONFLICT(user_id) DO UPDATE SET revision=excluded.revision
                """, player.id());
    }
}

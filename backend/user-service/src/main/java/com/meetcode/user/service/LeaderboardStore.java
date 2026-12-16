package com.meetcode.user.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
class LeaderboardStore {
    private static final String ELIGIBLE = """
            u.status='ACTIVE' AND EXISTS (SELECT 1 FROM app.rating_histories h WHERE h.user_id=u.id)
            """;
    private static final String PUBLIC_FIELDS = "u.id,u.username,u.display_name,u.rating";

    record Player(UUID id, String username, String displayName, int rating) {}
    record Change(UUID id, long revision, Integer rating) {}

    private final JdbcTemplate sql;
    LeaderboardStore(JdbcTemplate sql) { this.sql = sql; }

    boolean lockProjection() {
        return Boolean.TRUE.equals(sql.queryForObject("SELECT pg_try_advisory_xact_lock(4636456665116281)", Boolean.class));
    }

    List<Change> pending() {
        return sql.query("""
                SELECT c.user_id,c.revision,u.rating FROM app.leaderboard_changes c
                LEFT JOIN app.users u ON u.id=c.user_id AND
                """ + ELIGIBLE + " ORDER BY c.revision LIMIT 250", (row, index) ->
                new Change(row.getObject(1, UUID.class), row.getLong(2), row.getObject(3, Integer.class)));
    }

    void acknowledge(List<Change> changes) {
        sql.batchUpdate("DELETE FROM app.leaderboard_changes WHERE user_id=? AND revision=?",
                changes.stream().map(change -> new Object[]{change.id(), change.revision()}).toList());
    }

    List<Player> rebuildPage(UUID after) {
        return sql.query("SELECT " + PUBLIC_FIELDS + " FROM app.users u WHERE " + ELIGIBLE
                + " AND (CAST(? AS uuid) IS NULL OR u.id>?) ORDER BY u.id LIMIT 500",
                LeaderboardStore::player, after, after);
    }

    List<Player> page(long offset, int size) {
        return sql.query("SELECT " + PUBLIC_FIELDS + " FROM app.users u WHERE " + ELIGIBLE
                + " ORDER BY u.rating DESC,u.id DESC LIMIT ? OFFSET ?", LeaderboardStore::player, size, offset);
    }

    long count() {
        return sql.queryForObject("SELECT count(*) FROM app.users u WHERE " + ELIGIBLE, Long.class);
    }

    Long rank(Player player) {
        return sql.queryForObject("SELECT 1+count(*) FROM app.users u WHERE " + ELIGIBLE + " AND (u.rating,u.id)>(?,?)",
                Long.class, player.rating(), player.id());
    }

    List<Player> players(List<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        String idsText = String.join(",", ids.stream().map(UUID::toString).toList());
        return sql.query("SELECT " + PUBLIC_FIELDS + " FROM app.users u WHERE " + ELIGIBLE
                + " AND u.id=ANY(string_to_array(?,',')::uuid[])", LeaderboardStore::player, idsText);
    }

    private static Player player(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new Player(row.getObject(1, UUID.class), row.getString(2), row.getString(3), row.getInt(4));
    }
}

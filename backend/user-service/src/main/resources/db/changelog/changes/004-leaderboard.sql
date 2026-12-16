--liquibase formatted sql
--changeset meetcode:user-004-leaderboard
ALTER TABLE app.rating_histories ADD COLUMN delta integer GENERATED ALWAYS AS (new_rating - old_rating) STORED;

CREATE SEQUENCE app.leaderboard_change_revision;

CREATE TABLE app.leaderboard_changes (
    user_id uuid PRIMARY KEY,
    revision bigint NOT NULL DEFAULT nextval('app.leaderboard_change_revision')
);
CREATE INDEX ix_leaderboard_change_revision ON app.leaderboard_changes(revision);
CREATE INDEX ix_users_leaderboard ON app.users(rating DESC,id DESC) WHERE status='ACTIVE';

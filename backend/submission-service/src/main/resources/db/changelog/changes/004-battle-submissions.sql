--liquibase formatted sql
--changeset meetcode:submission-004-battle-submissions
CREATE INDEX ix_submissions_battle_time ON app.submissions(battle_id, submitted_at, id)
    WHERE battle_id IS NOT NULL;
CREATE TABLE app.battle_acceptance_seals (
    battle_id uuid PRIMARY KEY,
    deadline timestamptz NOT NULL,
    sealed_at timestamptz NOT NULL CHECK (sealed_at >= deadline)
);

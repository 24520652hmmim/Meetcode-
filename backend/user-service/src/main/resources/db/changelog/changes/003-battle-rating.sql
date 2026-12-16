--liquibase formatted sql
--changeset meetcode:user-003-battle-rating
CREATE TABLE app.processed_rating_battles (
    battle_id uuid PRIMARY KEY,
    event_id uuid NOT NULL UNIQUE,
    first_user_id uuid NOT NULL,
    second_user_id uuid NOT NULL,
    winner_id uuid,
    reason text NOT NULL CHECK (reason IN ('ACCEPTED', 'DRAW', 'FORFEIT')),
    finished_at timestamptz NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (first_user_id <> second_user_id),
    CHECK (winner_id IS NULL OR winner_id IN (first_user_id, second_user_id)),
    CHECK ((reason = 'DRAW') = (winner_id IS NULL))
);

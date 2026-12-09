--liquibase formatted sql
--changeset meetcode:battle-002-lifecycle
CREATE TABLE app.battles (
    id uuid PRIMARY KEY,
    state text NOT NULL CHECK (state IN ('WAITING','ACTIVE','FINISHED','CANCELLED')),
    invitation_hash char(64) UNIQUE,
    language text NOT NULL CHECK (language IN ('PYTHON','CPP','JAVA')),
    problem jsonb NOT NULL CHECK (jsonb_typeof(problem) = 'object'),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    deadline timestamptz,
    finished_at timestamptz,
    next_check_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (expires_at >= created_at),
    CHECK (state NOT IN ('ACTIVE','FINISHED') OR deadline IS NOT NULL),
    CHECK ((state IN ('FINISHED','CANCELLED')) = (finished_at IS NOT NULL))
);

CREATE TABLE app.battle_participants (
    battle_id uuid NOT NULL REFERENCES app.battles(id),
    user_id uuid NOT NULL,
    seat smallint NOT NULL CHECK (seat BETWEEN 1 AND 2),
    joined_at timestamptz NOT NULL,
    released_at timestamptz,
    PRIMARY KEY (battle_id,user_id),
    UNIQUE (battle_id,seat)
);
CREATE UNIQUE INDEX uq_battle_active_participant ON app.battle_participants(user_id) WHERE released_at IS NULL;
CREATE INDEX ix_battle_history ON app.battle_participants(user_id,joined_at DESC,battle_id DESC);
CREATE INDEX ix_battle_waiting ON app.battles(expires_at,id) WHERE state='WAITING';
CREATE INDEX ix_battle_active ON app.battles(next_check_at,deadline,id) WHERE state='ACTIVE';

CREATE TABLE app.battle_submissions (
    submission_id uuid PRIMARY KEY,
    battle_id uuid NOT NULL,
    user_id uuid NOT NULL,
    submitted_at timestamptz NOT NULL,
    status text NOT NULL CHECK (status IN ('PENDING','QUEUED','RUNNING','ACCEPTED','WRONG_ANSWER',
        'TIME_LIMIT_EXCEEDED','MEMORY_LIMIT_EXCEEDED','COMPILATION_ERROR','RUNTIME_ERROR','SYSTEM_ERROR')),
    FOREIGN KEY (battle_id,user_id) REFERENCES app.battle_participants(battle_id,user_id),
    UNIQUE (battle_id,submission_id)
);

CREATE TABLE app.battle_results (
    battle_id uuid PRIMARY KEY REFERENCES app.battles(id),
    winner_id uuid,
    winner_submission_id uuid,
    reason text NOT NULL CHECK (reason IN ('ACCEPTED','DRAW','FORFEIT','ROOM_EXPIRED','ROOM_CANCELLED','UNRESOLVED')),
    decided_at timestamptz NOT NULL,
    FOREIGN KEY (battle_id,winner_id) REFERENCES app.battle_participants(battle_id,user_id),
    FOREIGN KEY (battle_id,winner_submission_id) REFERENCES app.battle_submissions(battle_id,submission_id),
    CHECK ((winner_submission_id IS NOT NULL) = (reason='ACCEPTED')),
    CHECK ((winner_id IS NOT NULL) = (reason IN ('ACCEPTED','FORFEIT')))
);

CREATE TABLE app.battle_inbox (
    event_id uuid PRIMARY KEY,
    payload_hash char(64) NOT NULL,
    received_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE app.battle_outbox (
    event_id uuid PRIMARY KEY,
    battle_id uuid NOT NULL UNIQUE REFERENCES app.battles(id),
    payload jsonb NOT NULL,
    next_attempt_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    attempts integer NOT NULL DEFAULT 0,
    lease_token uuid,
    lease_until timestamptz,
    published_at timestamptz,
    CHECK ((lease_token IS NULL) = (lease_until IS NULL))
);
CREATE INDEX ix_battle_outbox_due ON app.battle_outbox(next_attempt_at) WHERE published_at IS NULL;

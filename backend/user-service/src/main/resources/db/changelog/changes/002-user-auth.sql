--liquibase formatted sql
--changeset meetcode:user-002-identity
CREATE TABLE app.users (
    id UUID PRIMARY KEY,
    username VARCHAR(32) NOT NULL CONSTRAINT uq_users_username UNIQUE,
    email VARCHAR(254) NOT NULL CONSTRAINT uq_users_email UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    rating INTEGER NOT NULL DEFAULT 1200 CHECK (rating >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_username_canonical CHECK (username ~ '^[a-z0-9_]{3,32}$'),
    CONSTRAINT ck_email_canonical CHECK (email = lower(btrim(email)) AND length(email) > 3),
    CONSTRAINT ck_display_name CHECK (display_name = btrim(display_name) AND length(display_name) BETWEEN 1 AND 80)
);
CREATE TABLE app.roles (
    id SMALLINT PRIMARY KEY,
    name VARCHAR(32) NOT NULL UNIQUE CHECK (name IN ('USER', 'ADMIN'))
);
INSERT INTO app.roles (id, name) VALUES (1, 'USER'), (2, 'ADMIN');
CREATE TABLE app.user_roles (
    user_id UUID NOT NULL REFERENCES app.users(id),
    role_id SMALLINT NOT NULL REFERENCES app.roles(id),
    PRIMARY KEY (user_id, role_id)
);
-- No cascading deletion of user audit records.
CREATE TABLE app.refresh_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app.users(id),
    token_hash CHAR(64) NOT NULL CONSTRAINT uq_refresh_hash UNIQUE,
    family_id UUID NOT NULL REFERENCES app.refresh_tokens(id),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    family_expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    replaced_by UUID REFERENCES app.refresh_tokens(id),
    revocation_reason VARCHAR(32),
    CHECK (expires_at > created_at AND expires_at <= family_expires_at),
    CHECK (token_hash ~ '^[a-f0-9]{64}$')
);
CREATE INDEX ix_refresh_user_created ON app.refresh_tokens(user_id, created_at DESC, id DESC);
CREATE INDEX ix_refresh_family ON app.refresh_tokens(family_id);
CREATE INDEX ix_refresh_expiry ON app.refresh_tokens(expires_at);
CREATE TABLE app.rating_histories (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app.users(id),
    battle_id UUID NOT NULL,
    old_rating INTEGER NOT NULL CHECK (old_rating >= 0),
    new_rating INTEGER NOT NULL CHECK (new_rating >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_rating_user_battle UNIQUE (user_id, battle_id)
);
CREATE INDEX ix_rating_user_created ON app.rating_histories(user_id, created_at DESC, id DESC);

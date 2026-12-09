--liquibase formatted sql
--changeset meetcode:submission-003-queue-recovery
ALTER TABLE app.outbox_events
    ADD COLUMN replay_count INTEGER NOT NULL DEFAULT 0 CHECK (replay_count >= 0),
    ADD COLUMN last_replayed_at TIMESTAMPTZ,
    ADD COLUMN last_replayed_by UUID;

CREATE INDEX ix_submissions_open_queue ON app.submissions (submitted_at, id)
    WHERE status IN ('PENDING', 'QUEUED', 'RUNNING');

CREATE INDEX ix_submissions_running_recovery ON app.submissions (updated_at, id)
    WHERE status = 'RUNNING';

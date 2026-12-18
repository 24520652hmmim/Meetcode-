--liquibase formatted sql
--changeset meetcode:submission-005-battle-submission-status
ALTER TABLE app.outbox_events DROP CONSTRAINT outbox_events_event_type_check;
ALTER TABLE app.outbox_events ADD CONSTRAINT outbox_events_event_type_check CHECK (event_type IN (
    'submission.requested.v1', 'submission.graded.v1', 'battle.submission.pending.v1',
    'battle.submission.queued.v1', 'battle.submission.running.v1', 'battle.submission.completed.v1'
));

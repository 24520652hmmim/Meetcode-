--liquibase formatted sql
--changeset meetcode:battle-004-outbox-correlation
ALTER TABLE app.battle_outbox ADD COLUMN correlation_id uuid;
UPDATE app.battle_outbox SET correlation_id=event_id WHERE correlation_id IS NULL;
ALTER TABLE app.battle_outbox ALTER COLUMN correlation_id SET NOT NULL;

--liquibase formatted sql
--changeset meetcode:battle-003-optional-battle-language
ALTER TABLE app.battles ALTER COLUMN language DROP NOT NULL;

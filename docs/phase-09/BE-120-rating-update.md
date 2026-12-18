# BE-120 Rating update

`battle.finalized.v1` includes the two participant IDs for finished battles. User Service consumes `user.rating.v1`, applies Elo for finished wins, forfeits and draws, and acknowledges cancelled battles without a rating update. Both private rooms and matchmaking battles follow this policy. The database locks player rows in a stable order. It updates both ratings and histories together and increments each JPA version to protect against stale profile edits. The listener acknowledges after commit.

For local setup, add `USER_RATING_ENABLED=true`, `RABBITMQ_USER_USER=meetcode_user` and `RABBITMQ_USER_PASSWORD=<generated password>` to `backend/user-service/.env`. Use the infrastructure RabbitMQ host, port and vhost. Run `./scripts/reprovision.sh`, apply the User Liquibase migration and restart both services. Provision the scoped broker account before enabling the consumer. Legacy finished events without participant IDs require authoritative enrichment before replay. Invalid events go to `user.rating.dlq.v1`.

See [BattleStore](../../backend/battle-service/src/main/java/com/meetcode/battle/repository/BattleStore.java), [BattleRatingListener](../../backend/user-service/src/main/java/com/meetcode/user/messaging/BattleRatingListener.java) and [BattleRatingService](../../backend/user-service/src/main/java/com/meetcode/user/service/BattleRatingService.java).

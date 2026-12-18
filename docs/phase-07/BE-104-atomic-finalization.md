# BE-104 Atomic finalization

[BattleService.resolve](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java) locks the battle row and checks the deadline and state. [BattleStore.finalizeBattle](../../backend/battle-service/src/main/java/com/meetcode/battle/repository/BattleStore.java) updates the expected state, inserts a result, releases both participants and writes `battle.finalized.v1` to the outbox in the same PostgreSQL transaction. A second worker observes the final state after taking the lock. Unique keys on the results and outbox tables enforce one row of each per battle.

Publication to RabbitMQ runs after the database transaction through the outbox relay. Retries may redeliver the same event ID. Downstream consumers can use that ID for deduplication.

[BattlePipelineIT](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) starts two finalization calls together against the same sealed snapshot, checks the selected winner, and verifies a single outbox row. The existing transaction and publisher are reused. Reviewed statically. Test execution remains pending.

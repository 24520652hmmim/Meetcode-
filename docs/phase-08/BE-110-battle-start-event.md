# BE-110 Battle Start Event

Private-room activation and automatic match creation publish `battle.started.v1` after a successful database commit. The payload contains the battle ID, pinned public problem identity, deadline and participants. Redis Pub/Sub sends the same start to Battle replicas. The room topic informs subscribed participants and the private start destination informs matched users who do not yet know the battle ID. Clients can reconcile a missed notification by fetching the REST snapshot.

See [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java), [BattleStarted.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleStarted.java) and [BattleRealtimeEvents.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleRealtimeEvents.java). Main sources compiled. Live post-commit delivery remains pending verification.

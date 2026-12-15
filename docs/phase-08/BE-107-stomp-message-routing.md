# BE-107 STOMP Message Routing

The allowed destinations are the exact room topic `/topic/battles/{battleId}` and the caller's `/user/queue/battle.start` and `/user/queue/battle.submission-status`. Spring resolves `/user` by the authenticated socket principal, allowing multiple tabs of the same account. Client `SEND` and other commands outside connection and subscription handling are rejected. Battle and Submission mutations continue through REST.

See [BattleSocketRouting.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleSocketRouting.java) and [BattleRealtimeEvents.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleRealtimeEvents.java). [BattleSocketRoutingTest.java](../../backend/battle-service/src/test/java/com/meetcode/battle/realtime/BattleSocketRoutingTest.java) covers blocked publishing and destinations. Test execution remains pending.

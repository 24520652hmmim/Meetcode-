# BE-108 Battle Room Subscription Authorization

For every room `SUBSCRIBE` frame, the inbound interceptor reads the authenticated account from the socket principal and checks PostgreSQL membership of the exact battle UUID. Admins follow the same participant rule. Wildcards, arbitrary topics and the resolved internal queues of other sessions are denied. The private submission path derives the recipient from the canonical Submission Service record and verifies battle membership before publishing.

See [BattleSocketRouting.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleSocketRouting.java), [BattleStore.java](../../backend/battle-service/src/main/java/com/meetcode/battle/repository/BattleStore.java), and [BattleSocketRoutingTest.java](../../backend/battle-service/src/test/java/com/meetcode/battle/realtime/BattleSocketRoutingTest.java). Test execution remains pending.

# BE-109 Connection and Session Management

Battle Service tracks open sockets and subscription IDs per replica. Limits are 512 sockets per process, four per account and 16 subscriptions per socket. Disconnect removes the session entry and Spring clears its subscriptions. Unsubscribe releases the subscription slot. Expired principals cannot subscribe, and a one-second sweep closes expired sockets. A first-message deadline, bounded transport buffers and negotiated heartbeats handle silent or slow clients.

Clients reconnect with a fresh ticket, re-subscribe and fetch REST state. There is no socket event replay. See [BattleSocketSessions.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleSocketSessions.java) and [BattleSocketConfiguration.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleSocketConfiguration.java). Runtime reconnect and limit behavior remain pending verification.

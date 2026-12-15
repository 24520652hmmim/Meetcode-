# BE-105 Spring WebSocket Configuration

Battle Service uses Spring's native WebSocket/STOMP endpoint at `/ws/battles`, with the simple broker handling `/topic` and `/queue` and `/user` resolving private destinations. Configuration installs exact origin checks, ordered receipt/publication, JSON serialization with the shared mapper, transport limits and heartbeats. The Gateway forwards upgrades via `ws` or `wss` according to the configured Battle Service upstream. See [feature flags and startup](BATTLE_REALTIME.md#local-setup).

[BattleSocketConfiguration.java](../../backend/battle-service/src/main/java/com/meetcode/battle/realtime/BattleSocketConfiguration.java) and [GatewayConfiguration.java](../../backend/api-gateway/src/main/java/com/meetcode/gateway/config/GatewayConfiguration.java) compile. Live proxy and socket negotiation remain pending verification.

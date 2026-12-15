# BE-092 Redis matchmaking queue

Battle Service stores waiting players in Redis. The Phase 07 implementation was introduced in commit `980f52c`. BE-092 covers enqueue, queue status, and removal of a waiting player.

## API behavior

| Method | Path | Behavior |
| --- | --- | --- |
| POST | `/api/v1/matchmaking` | Reads the user ID from the authenticated JWT and fetches the current rating from User Service. Returns `QUEUED` for a waiting player. |
| GET | `/api/v1/matchmaking` | Returns `IDLE` or `QUEUED` for the waiting queue. Can report `RESERVED` or `MATCHED` when later matchmaking stages have taken over. |
| DELETE | `/api/v1/matchmaking` | Removes the caller's waiting entry and returns `IDLE`, including when the caller was already absent. Returns `409 MATCH_ALREADY_RESERVED` if the player is being assigned a match. |

The endpoints require a user JWT and `BATTLE_ENABLED=true`. Set `BATTLE_ROUTES_ENABLED=true` to access them through the Gateway. Redis connection settings use `REDIS_HOST`, `REDIS_PORT`, and `REDIS_PASSWORD`. The waiting queue is capped at 10,000 players across languages. Battle Service returns `503 MATCH_QUEUE_FULL` at capacity and `503 MATCH_QUEUE_UNAVAILABLE` when access to Redis fails.

## Redis representation

| Key | Type | Contents |
| --- | --- | --- |
| `{meetcode:battle}:rating` | Sorted set | All waiting users, scored by rating. |
| `{meetcode:battle}:age` | Sorted set | User ID scored by enqueue time in epoch milliseconds from Redis `TIME`. |
| `{meetcode:battle}:entries` | Hash | User ID mapped to JSON with `user`, `rating` and `enqueuedAt`. |

The shared Redis Cluster hash tag keeps the keys in the same slot. Lua removes the rating index member, age index member and metadata in the same cancel call. A repeated enqueue preserves the original entry and waiting time. When upgrading, the first queue operation merges existing `rating:PYTHON`, `rating:CPP` and `rating:JAVA` indexes into `rating` and removes the legacy index keys. Queue timestamps and reservations are retained.

## Implementation and verification

- [BattleController.java](../../backend/battle-service/src/main/java/com/meetcode/battle/controller/BattleController.java) exposes the authenticated queue endpoints.
- [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java) checks active battles and maps queue results to API responses.
- [MatchQueue.java](../../backend/battle-service/src/main/java/com/meetcode/battle/matching/MatchQueue.java) calls [matchmaking.lua](../../backend/battle-service/src/main/resources/redis/matchmaking.lua) through `StringRedisTemplate`.
- [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) checks queue cancellation and re-enqueue with a new rating. It also checks that migrated entries from previously separate language queues can match.

Code inspection confirmed the enqueue and cancel paths. The new integration test was reviewed statically. Test execution and runtime acceptance remain pending.

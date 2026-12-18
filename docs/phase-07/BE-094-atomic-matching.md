# BE-094 Atomic matching

Battle Service uses a Redis reservation and a separate PostgreSQL transaction to create a battle for two waiting players. The implementation was introduced in commit `980f52c`.

## Reservation and creation

1. `MatchQueue.reserve()` generates a match UUID. In one Lua invocation, Redis removes both selected players from the waiting indexes, records the match ID in each user's `holds` entry, saves the pair in `reservations`, and adds a recovery deadline to `due`. The recovery deadline is 30 seconds after reservation.
2. `BattleJobs.match()` requests one published problem snapshot to share between both players. `BattleService.createMatch()` acquires a PostgreSQL advisory lock for the match, then user locks in UUID order. It checks that the same Redis reservation still exists, that the battle ID is unused, and that both users are available. It commits the active battle and both participant rows together, using the reservation UUID as the battle ID.
3. `releaseMatch()` acquires the same locks and checks PostgreSQL for the battle ID. A committed battle clears the Redis holds. If the battle was never committed, Lua restores players who still have the same hold, are within the maximum wait, and have no active participation. Restored players keep their original enqueue metadata. The scheduler picks up due reservations on a later pass after a worker failure.

This flow assumes the Redis reservation survives until recovery. PostgreSQL guards against duplicate committed battles even if a worker retries. Redis and PostgreSQL updates are reconciled through the reservation, with no cross-store transaction.

## Implementation and verification

- [matchmaking.lua](../../backend/battle-service/src/main/resources/redis/matchmaking.lua) applies the paired Redis transitions.
- [BattleJobs.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleJobs.java) recovers due holds and starts new matches.
- [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java) creates matches and reconciles Redis with PostgreSQL.
- [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) covers competing reserve calls, replaying a committed create, and recovering an uncommitted reservation with the original enqueue metadata. The recovery fixture forces the deadline to be due and calls the same service method as the scheduler.

The implementation and test cases were reviewed statically. Runtime verification remains pending.

# BE-095 Prevent duplicate matchmaking

Battle Service allows one waiting entry or in-progress matchmaking hold per user. PostgreSQL additionally allows one unreleased battle participation per user, including a waiting private room. The implementation was introduced in commit `980f52c`.

## Duplicate prevention

- Lua indexes queue metadata and holds by user UUID. It checks `holds` first and returns `RESERVED`. Otherwise, it checks `entries` and returns `QUEUED` if a waiting entry already exists. A repeated request preserves the original rating and enqueue time.
- Reserving a match removes both waiting entries and creates both holds in the same Lua invocation. A second worker cannot reserve the same waiting entries, and a reserved user cannot add another entry. Queue cancellation during a reservation returns `409 MATCH_ALREADY_RESERVED`.
- Battle Service uses transaction-scoped user locks for private room admission and matchmaking. An account already participating in a battle gets `409 BATTLE_ALREADY_ACTIVE` when trying to enqueue. Private room creation and joining check both participation and Redis queue status.
- PostgreSQL enforces `uq_battle_active_participant` on `user_id` where `released_at IS NULL`. The battle and participant keys also protect against repeated inserts for the same battle ID, user or seat.

## Implementation and verification

- [matchmaking.lua](../../backend/battle-service/src/main/resources/redis/matchmaking.lua) owns the waiting and hold transitions.
- [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java) and [BattleStore.java](../../backend/battle-service/src/main/java/com/meetcode/battle/repository/BattleStore.java) enforce admission checks and acquire PostgreSQL locks.
- [002-battles.sql](../../backend/battle-service/src/main/resources/db/changelog/changes/002-battles.sql) defines the participant constraints.
- [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) checks concurrent enqueues, blocked requeue during a reservation, and rejection after battle creation.

The implementation and test cases were reviewed statically. Runtime verification remains pending.

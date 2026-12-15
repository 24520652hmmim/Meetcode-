# BE-098 Timer

Battle Service uses PostgreSQL time and persists timestamps so the deadline survives a restart.

| Setting | Default | Behavior |
| --- | --- | --- |
| `BATTLE_ROOM_SECONDS` | 300 | Maximum time a private room waits for a second player, stored as `expires_at`. |
| `BATTLE_DURATION_SECONDS` | 900 | Active submission window, stored as `deadline` when the room joins or the automatic match is created. |
| `BATTLE_SETTLEMENT_SECONDS` | 1800 | Time after the active deadline to reconcile unresolved grading results. |

With Battle enabled, a scheduler polls with a 1.5-second fixed delay. Its claim query reads persisted due times, locks up to eight available rows with `FOR UPDATE SKIP LOCKED`, and advances their `next_check_at` by 10 seconds. A restarted or peer instance can claim the work once that time is due. The scheduler controls when cleanup or settlement runs. Admission compares the current server time against the stored deadline directly, so a delayed scheduler does not extend the submission window.

- [BattleJobs.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleJobs.java) polls for due rooms and battles.
- [BattleStore.java](../../backend/battle-service/src/main/java/com/meetcode/battle/repository/BattleStore.java#L83) claims work from persisted timestamps.
- [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) includes a fixture that makes a stored room expiry due, checks the claim delay and runs finalization twice. Static review only. A process-restart smoke test remains pending.

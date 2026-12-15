# BE-097 Battle state machine

| Starting state | Next state | Trigger |
| --- | --- | --- |
| New private room | `WAITING` | Creator claims seat one. |
| New automatic match | `ACTIVE` | Both participants are inserted with the battle. |
| `WAITING` | `ACTIVE` | A second user joins before room expiry. |
| `WAITING` | `CANCELLED` | Participant cancels or the room expires. |
| `ACTIVE` | `FINISHED` | Concession before the deadline, or a resolved win or draw after it. |
| `ACTIVE` | `CANCELLED` | Results remain unresolved at the settlement cutoff. |

`FINISHED` and `CANCELLED` are terminal. The service checks transitions under a row lock for join and finalization. PostgreSQL applies state predicates to writes and rejects state values outside the four allowed values. Finalization commits the state, result, participant release and outbox together.

- [Battles.java](../../backend/battle-service/src/main/java/com/meetcode/battle/domain/Battles.java) declares the states and result reasons.
- [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java) decides when to activate or finalize. [BattleStore.java](../../backend/battle-service/src/main/java/com/meetcode/battle/repository/BattleStore.java) applies the guarded updates.
- [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) covers concurrent joins, room expiry and finalization. Reviewed statically. Runtime verification remains pending.

# BE-099 Cancellation and timeout

| Situation | Outcome |
| --- | --- |
| Participant cancels a waiting room | `CANCELLED`, `ROOM_CANCELLED` |
| Waiting room reaches expiry | `CANCELLED`, `ROOM_EXPIRED` |
| Participant concedes during the active submission window | `FINISHED`, `FORFEIT`, opponent wins |
| Attempt to concede at or after the active deadline while settlement is pending | `409 BATTLE_AWAITING_RESULTS` |
| Deadline passes and the sealed submission snapshot has a winner | `FINISHED`, `ACCEPTED` |
| Deadline passes and every eligible submission is settled with no pass | `FINISHED`, `DRAW` |
| Settlement cutoff arrives with relevant jobs still unresolved or no usable sealed snapshot | `CANCELLED`, `UNRESOLVED`, no winner |

The deadline closes admission. Battle can stay `ACTIVE` while reconciliation waits for results. Any eligible pending submission may still produce a faster accepted result. See the [winner rule](BE-102-winner-rule.md). Once finalized, a repeat cancel returns the terminal view. A row lock and a state-conditional write protect the transaction that persists the result, releases the participants and writes the finalization outbox event.

- [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java) handles manual cancellation and settlement.
- [BattleWinner.java](../../backend/battle-service/src/main/java/com/meetcode/battle/domain/BattleWinner.java) decides the result from the sealed snapshot.
- [BattleWinnerTest.java](../../backend/battle-service/src/test/java/com/meetcode/battle/domain/BattleWinnerTest.java) covers draw and unresolved outcomes. [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) covers repeat finalization of an expired room. Reviewed statically. Runtime verification remains pending.

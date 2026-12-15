# BE-102 Winner rule

After the battle deadline, Battle Service reads the sealed Submission snapshot and only ranks `ACCEPTED` submissions recorded before the deadline. Ranking compares these fields in order, with lower values first.

1. `executionTimeMs`, the canonical execution time reported by Evaluation.
2. `submittedAt`, the server acceptance time written by Submission Service.
3. `memoryUsedKb`, the measured memory usage reported by Evaluation. This is a runtime measurement. It does not represent asymptotic space complexity.

A later 80 ms submission beats an earlier 100 ms submission. At the same runtime, the earlier server acceptance wins. If both runtime and acceptance time match, the lower memory value wins. An exact tie between different players is a `DRAW`. Submission ID only selects a representative submission when all ranking keys tie within one player's own submissions.

Pending jobs can still end up faster, so Battle waits for terminal verdicts. Missing runtime prevents ranking when both players have accepted jobs. Missing memory prevents ranking when both players have accepted jobs tied at the best runtime and time of acceptance. In either case the result remains open until the settlement cutoff, then becomes `CANCELLED` with reason `UNRESOLVED`. If only one player passes, missing measurements cannot change which player won. If nobody passes and all jobs have settled, the result is `DRAW`. Manual concession retains its existing separate forfeit path.

[BattleWinner](../../backend/battle-service/src/main/java/com/meetcode/battle/domain/BattleWinner.java) applies the rule. The private [Battle contract](../../backend/common/src/main/java/com/meetcode/common/BattleContract.java) carries the nullable metrics, read by [BattleSubmissionLedger](../../backend/submission-service/src/main/java/com/meetcode/submission/service/BattleSubmissionLedger.java) from the canonical result for the current attempt. Evaluation supplies the maximum observed execution time and memory across cases. The RabbitMQ event contract remains compatible.

[BattleWinnerTest](../../backend/battle-service/src/test/java/com/meetcode/battle/domain/BattleWinnerTest.java) covers ranking, ties, pending jobs and missing metrics. [BattlePipelineIT](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) checks the deadline gate and the faster later submission. Reviewed statically. Test execution remains pending.

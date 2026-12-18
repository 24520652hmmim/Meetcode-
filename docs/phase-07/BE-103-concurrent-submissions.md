# BE-103 Concurrent submissions

Submission Service assigns a server timestamp in the acceptance transaction while holding a per-battle PostgreSQL lock. Deadline sealing takes the same lock. This ensures that accepted submissions are visible to the sealed snapshot and new jobs cannot enter after the seal. The query includes pending jobs and joins canonical measurements when available.

Battle can consume grades in any delivery order. Its final ranking uses the sealed snapshot after the deadline. Event arrival order does not become a ranking field. For example, a later submission can finish grading first and win on runtime, but an eligible unfinished submission may still change the result until it has a verdict.

- [SubmissionPipelineIT](../../backend/submission-service/src/test/java/com/meetcode/submission/SubmissionPipelineIT.java) covers simultaneous requests, pinned versions, sealed admission, and measured versus pending rows in the snapshot.
- [BattlePipelineIT](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) exercises reverse grading order and settlement while an eligible later submission is pending.
- [BattleWinnerTest](../../backend/battle-service/src/test/java/com/meetcode/battle/domain/BattleWinnerTest.java) covers identical acceptance timestamp and runtime with a memory tie-breaker.

Reviewed statically. Test execution remains pending.

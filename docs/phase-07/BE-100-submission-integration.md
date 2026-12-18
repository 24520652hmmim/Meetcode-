# BE-100 Submission integration

`POST /api/v1/submissions` accepts an optional `battleId`. A battle submission includes the existing problem ID, language and source code. Submission Service authorizes the authenticated user through the machine-authenticated Battle endpoint `POST /internal/v1/battles/{id}/admission`.

Battle checks membership, `ACTIVE` state, the persisted deadline, and the pinned problem ID. Each participant supplies their language with each submission. The language must appear in the pinned problem's supported language list. Admission returns that snapshot and the deadline. Submission Service derives the evaluation version and judge limits from the snapshot. Solo submissions use the existing problem metadata flow.

The acceptance writer rechecks the deadline and battle seal while holding the per-battle PostgreSQL transaction lock in Submission Service. It uses the database acceptance time for the stored submission timestamp. Snapshot sealing takes the same lock, so a new submission cannot enter a sealed snapshot. A previously committed idempotent request can still return its original response after the deadline.

- [BattleService.java](../../backend/battle-service/src/main/java/com/meetcode/battle/service/BattleService.java#L74) enforces admission checks.
- [SubmissionService.java](../../backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionService.java) selects the pinned metadata and [SubmissionAcceptanceWriter.java](../../backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionAcceptanceWriter.java) persists acceptance.
- [BattlePipelineIT.java](../../backend/battle-service/src/test/java/com/meetcode/battle/BattlePipelineIT.java) covers two participants choosing different supported languages for the same pinned problem, an unsupported language, an outsider and an expired deadline. [SubmissionPipelineIT.java](../../backend/submission-service/src/test/java/com/meetcode/submission/SubmissionPipelineIT.java) covers simultaneous acceptance and rejection after sealing with a mocked admission client. Reviewed statically. Runtime verification remains pending.

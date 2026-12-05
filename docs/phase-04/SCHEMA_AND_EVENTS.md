# Schema and event contracts

```mermaid
erDiagram
    submissions ||--o| submission_results : canonical
    submission_results ||--o{ test_case_results : internal_metrics
    submissions ||--o{ outbox_events : durable_events
    submissions ||--o{ submission_idempotency : acceptance_key
```

User/problem IDs are snapshots without cross-service FKs. submissions stores owner, source/private SHA, immutable problem version/difficulty/skills/language/limits, one attempt, status/timestamps/version. Results have a single PK per submission and canonical normalized result fingerprint. Per-case data contains visibility/index/verdict/metrics only, no IO or compiler output. processed_messages records consumer/event payload hashes/outcomes and safe conflict counters. Rate windows have user/window PK. All tables are Submission-owned, created through an appended Liquibase child; Phase01 baseline unchanged. Runtime DML grants are inherited from the existing schema-default privileges; migration metadata stays in restricted schema.

JPA validates the mapped immutable Submission entity; concurrency-critical writes, SQL projections, advisory locks, quota upsert and outbox claims use parameterized JdbcTemplate and an explicit JdbcTransactionManager. No JPA write cache or repository is used to race those writes. JDBC transactions ensure source/outbox/key/quota commit together. Optimistic row_version increments on canonical state changes. PostgreSQL is required; H2 is not a replacement.

State: PENDING->QUEUED->RUNNING->terminal with forward skips. Confirmation changes only PENDING toQUEUED; later confirmation cannot regress RUNNING/terminal. Started locks aggregate first and ignores stale/late delivery. Completed locks aggregate first, writes result/inbox/terminal status/graded outbox in one transaction. Server Clock supplies canonical gradedAt, not worker time. Metrics are maxima per-case runtime and peakKiB, absent when unavailable. Counts0..100, accepted total>0 andpassed=total, wrong answerpassed<total; per-case indices unique0..99. Worker time is validated around submission/future bounds but not used as canonical commit timestamp.

Event schemas are under events/*.schema.json. Typed JSON dispatch is routing-key/type allowlisted; schemaVersion1, UUIDs, properties messageId/correlationId match payload. No Java class/polymorphic headers are trusted. Default maxevent256KiB; unknown v1 fields rejected. Optional case order normalized before fingerprints. Same eventId/hash is duplicate; same ID/different hash conflicts. Different ID but same terminal result is harmless duplicate; conflicting terminal preserves first and rejects to DLQ. Unknown submission rejects to DLQ; wrong attempt on existing row is stale ACK. DB failure rolls back; delivery retries at most3 for DB/IO before reject, without tight requeue loops.

| Durable topic exchange | Key | Durable queue |
|---|---|---|
| submission.events | submission.requested.v1 | evaluation.requested.v1 |
| evaluation.events | evaluation.started.v1 / evaluation.completed.v1 | submission.evaluation.v1 |
| submission.events | submission.graded.v1 | battle.graded.v1 and recommendation.graded.v1 independently |
| meetcode.dlx | submission.evaluation.failed.v1 | submission.evaluation.dlq.v1 |

Requested has stable event/correlation/submission/attempt/problem/version/language/time, never source. Worker fetches protected execution data and pinned Problem artifacts separately. Graded uses only persisted owner/problem/version/difficulty/skills/verdict/submittedAt/gradedAt. SYSTEM_ERROR emits no graded event. No future Battle/Recommendation consumer or actual evaluator is started by production code. TestEvaluator exists only under src/test and does not inspect or execute source.

Leased outbox uses DB UTC, FOR UPDATE SKIP LOCKED, one claim immediately before each send. Claim commits before Rabbit I/O. Max20 per tick, lease30s, confirm5s plus validatedmargin, event IDs/payload stable. Persistent mandatory sends require positive correlated confirm and no returned message. Current lease token fences both success and failure writes; expired leases recover. Failure backoff1..60s with jitter; after20 unsuccessful claims FAILED is visible, never treated as successful. Crash after physical delivery but before DB mark causes duplicate publication. Canonical state/event uniqueness is durable; transport/execution is not exactly-once.

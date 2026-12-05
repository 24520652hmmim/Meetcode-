# MeetCode — Phase 04: Submission Service

**Execution mode:** FULL_AI — implement all 14 tasks, BE-040 through BE-053, including previously SELF tasks.  
**Milestone:** M2 — Online Judge.  
**Prerequisites:** Phase 01 infrastructure, Phase 02 authentication, Phase 03 Problem Service.  
**Stack:** Java 21, existing Spring Boot/Maven versions, PostgreSQL, Liquibase, Spring Security, Spring AMQP, RabbitMQ, Testcontainers.  
**Status:** Implementation specification, not an implementation or verified test report.

## 1. Objective and coding-agent instructions

Build the service that accepts authenticated source-code submissions, durably schedules asynchronous judging, exposes private submission history, and commits canonical verdicts from workers. Phase 04 must not execute untrusted code. A test-only evaluator simulates the future Evaluation Service using actual message contracts.

Before editing, read the actual Phase 01–03 implementation and specs, the complete backend roadmap, and the AI recommendation spec if present. Confirm actual Maven coordinates, package names, migration setup, API envelope, JWT issuer/audience, Problem Service internal contracts, RabbitMQ vhost and route ownership. Reuse existing dependencies and naming. This spec uses MeetCode branding; never change existing database, volume, vhost, package or token identity merely to rename it. Preserve frontend and legacy Node.js source, unrelated changes and applied migrations. Never delete volumes, reset Git, expose secrets or deploy. Use the existing pinned versions, do not upgrade dependencies arbitrarily.

If prerequisites are partially missing, implement safe local adapters/contracts and tests where possible, explicitly report missing cross-service verification; do not invent successful integration or bypass authentication. Correct genuine blocking defects with minimal scoped changes, report them. Execute tasks in dependency order (not necessarily numeric order), run tests and fix failures without requesting approval after every task. All tasks are AI-owned. Do not start Phase 05–13 product logic.

Non-goals: Docker runner, real compiler or judge, public battle submissions, matchmaking, Elo, WebSocket, LLM, Redis recommendation cache, generalized workflow framework, automatic rejudge or cancellation API. Phase 06 will extend retry/DLQ operations, recovery and scaling; Phase 04 must still prevent silent message loss and unsafe state transitions.

## 2. Architecture and responsibility

```mermaid
flowchart TD
  C[Client] -->|JWT / POST submissions| G[API Gateway]
  G --> S[Submission Service]
  S -->|Protected published metadata| P[Problem Service]
  S -->|Atomic transaction| D[(Submission PostgreSQL)]
  D --> O[Outbox relay]
  O -->|requested event| Q[RabbitMQ]
  Q -. Phase 05 .-> W[Evaluation Worker]
  W -. Protected source / pinned problem data .-> S
  W -. completed or started event .-> Q
  Q --> R[Result consumer]
  R -->|Atomic verdict + inbox + graded outbox| D
  O -->|graded event| Q
  Q -. Phase 07 / 13 .-> B[Battle / Recommendation]
```

Submission Service owns its database and canonical submission status. Problem Service owns metadata and private tests; evaluator owns execution, not canonical submission DB. No cross-service database access. Gateway routes only public paths. Default port 8083; use existing Phase 01 environment variables and dedicated database runtime/migration roles. Keep service management endpoints private.

Suggested packages (adapt to actual code): `controller`, `dto`, `domain`, `repository`, `service`, `security`, `integration.problem`, `integration.messaging`, `outbox`, `config`, `exception`. Shared `common` may hold stable wire records/envelope but not submission entities, repositories or domain services. Prefer constructor injection, explicit transactional boundaries and typed DTOs. Keep HTTP and RabbitMQ I/O outside database locks except the short bounded transaction that applies a result (no external calls inside it).

## 3. PostgreSQL model and invariants

Use Liquibase additive changesets, Hibernate `ddl-auto=validate`, UTC timestamptz and bounded pool. Use UUID submission/user/event/attempt IDs; problem ID follows Phase 03 wire type (opaque stable string, never coerce to UUID unless actual contract guarantees it). No FKs to other services.

| Table | Fields and invariants |
|---|---|
| `submissions` | `id` UUID PK; `user_id` UUID; `problem_id` varchar; `problem_version` positive integer; `difficulty` EASY/MEDIUM/HARD; `skill_ids` jsonb array snapshot; `language` PYTHON/CPP/JAVA; `source_code` text; `source_sha256` char(64); `battle_id` nullable UUID reserved; `status`; `attempt_id` UUID unique; `submitted_at`, `queued_at`, `started_at`, `graded_at`, `updated_at` UTC nullable as appropriate; `row_version` optimistic version; snapshot limits if returned by Problem Service. |
| `submission_results` | `submission_id` PK/FK; `attempt_id`; `verdict`; `passed_test_cases`, `total_test_cases`, `execution_time_ms`, `memory_used_kb` nullable when unavailable; `failure_code` bounded allowlist for infrastructure failure; `created_at`. One canonical terminal result. |
| `test_case_results` | PK (`submission_id`, `case_index`) or equivalent; FK to result; optional bounded internal case identifier, visibility, verdict, runtime, memory. No raw input/output, expected output or arbitrary stdout/stderr; public API excludes individual hidden rows/IDs. |
| `outbox_events` | `event_id` UUID PK; `aggregate_id`; `event_type`; `schema_version`; `routing_key`; `payload` jsonb; `status` NEW/IN_FLIGHT/PUBLISHED/FAILED; `attempt_count`; `next_attempt_at`; `lease_owner`, `lease_until`, `lease_token`; `created_at`, `published_at`; safe error code. Unique `(aggregate_id,event_type)` for requested/graded events in this no-rejudge phase. |
| `processed_messages` | `consumer_name`, `event_id` composite PK; payload hash, submission ID, processed time, outcome. Record duplicate/conflict handling without logging payload. |
| `submission_idempotency` | PK (`user_id`, `idempotency_key`); request fingerprint; `submission_id` FK; created time. Retain at least 24h; no automatic key purge before retention. |
| `submission_rate_limits` | PK (`user_id`, `window_start`); accepted count; bounded cleanup of expired windows. Shared DB makes quota effective across replicas. |

Use CHECK constraints for enum values, nonnegative metrics, passed <= total when present, positive version, and terminal timestamp invariants; enforce application invariants too. Source length default <=64 KiB UTF-8; validate before storage. Use parameterized queries. Store source privately; no source in outbox, metrics, exceptions or logs. Do not persist bearer tokens. No password, account data, private test artifacts or Elo.

Indexes: `(user_id, submitted_at DESC, id DESC)`; `(user_id, problem_id, submitted_at DESC, id DESC)`; optional user/status index justified by query plan; outbox `(status,next_attempt_at,created_at)` and lease expiry index; idempotency created time and rate window cleanup index. Do not add speculative indexes. Tests verify migration re-run, role isolation, constraints and old data preserved. Include ERD in docs.

## 4. REST API contract

Use actual Phase 01 envelope `ApiResponse<T>` and `PageResponse<T>`, requestId, ISO timestamps and stable error codes. `202` is successful acceptance, not judgment. Gateway routes exact paths below and must not shadow Phase 02/03/13 routes. All public endpoints require valid user JWT, including ADMIN; no administrator read bypass for source. Derive UUID user ID from verified `sub`; reject client-supplied `userId`, `status`, `attemptId`, `verdict`, `skillIds` or version overrides. Map role consistently with Phase 02.

| Method | Path | Status / behavior |
|---|---|---|
| POST | `/api/v1/submissions` | 202 after committed row and outbox; Location points to detail. |
| GET | `/api/v1/submissions/{submissionId}` | 200 owner detail; otherwise 404. |
| GET | `/api/v1/users/me/submissions` | 200 own history, optional problemId, language, status and paging. |
| GET | `/api/v1/problems/{problemId}/submissions` | 200 own history for problem; no other users' records. |
| GET | `/internal/v1/submissions/{submissionId}/execution-data?attemptId={uuid}` | Evaluation machine only; private source and pinned metadata, no-store. |

Request example (optional `Idempotency-Key` header 1–128 visible ASCII characters, preferably UUID):

```json
{"problemId":"p-42","language":"PYTHON","sourceCode":"a,b=map(int,input().split())\nprint(a+b)"}
```

Battle ID is reserved, but reject any non-null battleId with a stable 422 `BATTLE_SUBMISSIONS_NOT_ENABLED` until Phase 07 supplies an authorized membership/deadline contract. Never silently downgrade a battle submission to practice. If frontend legacy API differs, document explicit migration/adapter rather than editing frontend now.

POST response example (enveloped; status is acceptance snapshot, not live queue state):

```json
{"success":true,"data":{"submissionId":"527dd59c-b32a-4718-9f63-8c0c54e44e13","problemId":"p-42","problemVersion":3,"status":"PENDING","submittedAt":"2026-12-05T12:00:00Z"},"requestId":"4d91ed83-6bb3-4c2c-9f9d-6852419e627a","timestamp":"2026-12-05T12:00:00Z"}
```

Detail includes id, problem/version, language, status, verdict if terminal, optional aggregate metrics and timestamps, and own source code if explicitly requested by documented `includeSource=true` (default false); `Cache-Control: no-store`. Never return internal attempt ID, worker metadata, raw logs or test artifacts. Aggregate counts are allowed, not hidden case specifics. History excludes source and per-case data; use projection queries and stable descending `(submittedAt,id)`. Page default 0, size 20, max 100, invalid filters/sorts 400, no arbitrary SQL sort. Empty list returns empty page. Do not call Problem Service per row; use pinned metadata. Public history remains available after problem archive. Cursor pagination deferred.

Errors: 400 invalid JSON/fields/filter/language enum, 401 invalid/missing user or machine credentials, 403 authenticated but unauthorized role/caller, 404 nonexistent or other owner's submission / unavailable published problem, 409 idempotency key mismatch, 413 oversized body or source, 415 wrong media type, 422 allowed enum but unsupported by selected problem or battle disabled, 429 quota exceeded with Retry-After, 503 authoritative dependency unavailable. Use existing compatible error codes; no raw upstream messages.

### 4.1 Acceptance and idempotency

Validate content type and bound HTTP body at gateway and service, including chunked requests (e.g. 512 KiB request cap; source UTF-8 max 64 KiB, nonblank; reject invalid Unicode/NUL). Normalize language enum; preserve exact source bytes/newlines, hash UTF-8. Do not use regex to judge safe code or run it. Optional client key fingerprint is canonical problemId, language, source hash and battleId; same key same content returns original acceptance snapshot and Location, even if Problem Service is now unavailable or version changed; same key different content returns 409. Lookup existing key before upstream metadata/quota. Race-safe unique constraint and rollback/re-read winner; a losing transaction must not consume quota or leave extra submission/outbox. No key means independent submission. Scope key by user, never global. A replay is not a new accepted submission and does not consume quota. Document retention boundary.

For new requests call `GET /internal/v1/problems/{id}/submission-metadata` using the Phase 03 `submission` machine credential, bounded connection/read timeouts and typed response. Validate current published version, skillIds, difficulty, supported language and limits; malformed metadata or timeout => 503, no submission/outbox. Snapshot immutable problem version, difficulty, skillIds before enqueueing. Never fetch latest again at evaluation. Archive after acceptance does not invalidate pinned historical version. Race with archive uses published metadata observed during request (document cross-service boundary). No distributed transaction between MongoDB and PostgreSQL. If new request passes validation, transaction consumes quota, inserts submission, idempotency record (if supplied), and requested outbox event. Return only after commit. Broker failure alone must not invalidate already accepted durable submission; readiness/degraded policy documented.

### 4.2 Internal execution data

Reuse Phase 03 interim machine auth pattern: separate `/internal/v1/**` security chain, distinct high-entropy evaluation credential, configured hash and constant-time verification, scoped allowlist, default deny; reject user JWT and other service credentials. Secret outside Git; private network + TLS for non-local. Gateway never routes `/internal/**`. No shared admin token or arbitrary caller identity header. Missing credential disables endpoint access, not auth. Verify submission and attempt ID association; only nonterminal current attempt is executable (terminal -> 409/410 documented). Return exact source, hash, pinned problem ID/version, language and limits, no user email or JWT. Worker retrieves private test data from Phase 03 separately. Use no-store; forbid body logging. Result messages arriving after worker fetched data are still handled idempotently. Phase 05 must handle already-terminal jobs as no-op, never start a new logical attempt automatically. Phase 13 reconciliation/history access is explicitly deferred to its own narrowly scoped API; no broad access added now.

## 5. State machine and verdicts

`PENDING -> QUEUED -> RUNNING -> terminal`, with forward skips allowed when broker/worker events outrun relay bookkeeping. Terminal statuses: `ACCEPTED`, `WRONG_ANSWER`, `TIME_LIMIT_EXCEEDED`, `MEMORY_LIMIT_EXCEEDED`, `COMPILATION_ERROR`, `RUNTIME_ERROR`, `SYSTEM_ERROR`. No public cancellation/rejudge now. The same logical attempt ID is assigned at acceptance and survives message redelivery and infrastructure retries; a future rejudge must explicitly introduce new attempt identity and contract. Transport duplicate != new attempt. `status` is authoritative; terminal verdict matches status. `gradedAt` is server commit-time logical timestamp, not trusted worker clock; track separately bounded worker execution metrics if needed.

| Event | Allowed effect |
|---|---|
| Requested outbox confirmed and routed | PENDING -> QUEUED; if RUNNING/terminal already, no status regression. Set queued timestamp if appropriate. |
| `evaluation.started.v1` | Current attempt, nonterminal -> RUNNING; duplicates no-op. |
| `evaluation.completed.v1` | Current attempt, any nonterminal -> terminal; atomically save result, inbox and canonical graded outbox for user-judged verdicts. |
| Duplicate, stale attempt, late started | No canonical overwrite. Record outcome/metric; ACK known harmless duplicates. |
| Conflicting terminal result | Preserve first committed terminal verdict; record sanitized conflict, quarantine or DLQ and ACK/reject per policy. Never emit a second graded event. |

Use row lock (`SELECT ... FOR UPDATE`) or atomic conditional update with transaction. Always lock same aggregate first when handling concurrent finalization. Test result before queue confirmation, late start, parallel conflicting completion, stale attempt and duplicate delivery. No exactly-once execution claim: only one durable canonical terminal state and one logical graded event, physical publication may repeat. `SYSTEM_ERROR` is an infrastructure outcome, not learner evidence; no `submission.graded.v1` for it. Phase 07 must account for infrastructure errors/timeouts separately via authoritative status or later event; no battle logic now.

## 6. RabbitMQ and event contracts

Use Phase 01 broker/vhost (preserve actual names), Spring AMQP typed JSON DTOs and explicit allowlist of event types; never deserialize arbitrary Java objects or trust polymorphic type headers. Set persistent delivery, durable exchanges/queues, publisher confirms and mandatory returns. Version all routing keys. Initial topology below is the canonical contract for later phases, replacing illustrative names from earlier chat. If existing topology differs, reconcile explicitly and document compatibility; never silently consume an existing production queue.

| Exchange (durable topic) | Routing key | Durable queue / owner |
|---|---|---|
| `submission.events` | `submission.requested.v1` | `evaluation.requested.v1` / future Evaluation Service |
| `evaluation.events` | `evaluation.started.v1` | `submission.evaluation.v1` / Submission Service |
| `evaluation.events` | `evaluation.completed.v1` | `submission.evaluation.v1` / Submission Service |
| `submission.events` | `submission.graded.v1` | Future independent Battle and Recommendation queues; provision `recommendation.graded.v1` and `battle.graded.v1` bindings now so early grades are retained until consumers exist. |
| `meetcode.dlx` | `submission.evaluation.failed.v1` | `submission.evaluation.dlq.v1` / Submission operations |

Provision exchanges, queues and bindings idempotently before relay startup using existing infrastructure bootstrap or narrowly privileged declarer. Never delete/recreate queues with messages to alter settings. Separate app credentials by service where feasible; submission publisher cannot publish as evaluator, evaluator may publish only evaluation events and read its job queue. Restrict consumer privileges; use existing local shared credential only if unavoidable and explicitly report local-only trust limitation. No public broker access. Add queue depth monitoring and document retention/storage implications of future queues accumulating events. Do not start consumers in future services yet. Phase 06 will handle richer DLQ/redrive and capacity policies. Configure bounded broker and confirm timeouts; no infinite synchronous retry.

### 6.1 Requested event (outbox)

```json
{
  "schemaVersion": 1,
  "eventId": "41000000-0000-4000-8000-000000000001",
  "correlationId": "a1000000-0000-4000-8000-000000000001",
  "submissionId": "527dd59c-b32a-4718-9f63-8c0c54e44e13",
  "attemptId": "42000000-0000-4000-8000-000000000001",
  "problemId": "p-42",
  "problemVersion": 3,
  "language": "PYTHON",
  "submittedAt": "2026-12-05T12:00:00Z"
}
```

No source in queue; evaluator fetches protected execution data by submission and attempt IDs and verifies metadata matches event. Use event ID as messageId, JSON content type, correlation ID as safe tracing identifier. Event ID and payload are stable across relay retries. Include AMQP event type header and validate against routing key; do not permit arbitrary class names. Document schema as JSON Schema or equivalent versioned examples plus contract tests. Event size bound configurable, default 256 KiB.

### 6.2 Evaluation events

Started contains schemaVersion, eventId, correlationId, submissionId, attemptId, startedAt (ISO UTC). Completed contains same identifiers, verdict, completedAt and optional metrics. Example:

```json
{
  "schemaVersion": 1,
  "eventId": "43000000-0000-4000-8000-000000000001",
  "correlationId": "a1000000-0000-4000-8000-000000000001",
  "submissionId": "527dd59c-b32a-4718-9f63-8c0c54e44e13",
  "attemptId": "42000000-0000-4000-8000-000000000001",
  "verdict": "ACCEPTED",
  "passedTestCases": 20,
  "totalTestCases": 20,
  "executionTimeMs": 120,
  "memoryUsedKb": 32768,
  "completedAt": "2026-12-05T12:00:03Z"
}
```

Metrics are illustrative, not benchmarks. Define executionTimeMs as maximum per-case measured runtime and memoryUsedKb as maximum measured KiB if available; absent rather than fabricate. Compile error/system error may omit counts/metrics. ACCEPTED requires total > 0 and passed == total; WRONG_ANSWER requires evidence of mismatch (passed < total). Other verdicts may have partial counts or no counts; counts bounded by published problem version max, and never exceed total. Optional `caseResults` bounded to version max (default 100), unique case indices, visibility PUBLIC/HIDDEN, verdict and metrics only; do not expose hidden rows. If caseResults omitted, persist aggregate only; no invented per-case results. Reject invalid enum, unsupported schema, oversize message, malformed IDs/timestamp, negative metrics and inconsistent counts. Do not trust worker claims to change submission user/problem/version/difficulty/skills. Validate unknown fields strictly for v1 or explicitly document safe additive fields. Raw compiler output, test files, code and JWT excluded.

### 6.3 Canonical graded event

After committing canonical judged result, create outbox event atomically. Match existing AI Recommendation spec (`submission.events`, `submission.graded.v1`):

```json
{
  "schemaVersion": 1,
  "eventId": "44000000-0000-4000-8000-000000000001",
  "submissionId": "527dd59c-b32a-4718-9f63-8c0c54e44e13",
  "userId": "45000000-0000-4000-8000-000000000001",
  "problemId": "p-42",
  "problemVersion": 3,
  "verdict": "ACCEPTED",
  "difficulty": "MEDIUM",
  "skillIds": ["array", "hash-table"],
  "submittedAt": "2026-12-05T12:00:00Z",
  "gradedAt": "2026-12-05T12:00:03Z"
}
```

Use submission snapshot fields only. AC/WA/TLE/MLE/CE/RE are represented by full verdict enum names. Exclude SYSTEM_ERROR, source code, test cases, email and token. Use correlation ID in AMQP properties; keep existing payload contract compatible. Optional battleId is future additive field and absent in this phase. No downstream projections now. Each downstream consumer must deduplicate independently; both receive events without competing for a single queue. Document requirement for future replay/reconciliation.

## 7. Transactional outbox, reliability and rate limits

### 7.1 Outbox relay

1. Accept submission and insert requested event in same PostgreSQL transaction; rollback together. Canonical result and graded outbox likewise commit together. No broker send in the acceptance transaction and no after-commit-only callback as sole delivery mechanism.
2. Scheduler claims eligible NEW or expired IN_FLIGHT rows using `FOR UPDATE SKIP LOCKED` (or proven equivalent), bounded batch (default 20) and lease owner/token/expiry. Commit claim before external publish. Use PostgreSQL UTC time for lease eligibility; no long database locks during network calls.
3. Publish persistent message with original eventId, mandatory routing and correlated publisher confirm. Only mark PUBLISHED after positive confirm and no return. Unroutable, NACK, timeout, connection failure are failures, not success. Use Spring AMQP correlation support and test return/confirm ordering. A positive confirm alone is not proof that a queue received the message. Update row only if lease token is current; late publisher cannot overwrite new lease. In same transaction mark submission QUEUED conditionally for requested event. Graded event does not mutate terminal state.
4. On failure persist safe error code and next retry with bounded exponential backoff/jitter (e.g. 1s to 60s); default alert/FAILED threshold 20 unsuccessful attempts with operator recovery. Preserve payload and eventId. FAILED is visible, never deleted as success; default submission remains PENDING with operational alert, not false graded result. Provide documented private maintenance procedure to requeue FAILED rows after fixing broker, with same IDs; no public redrive endpoint. Avoid automatic purge of unpublished events.
5. Crash after broker delivery but before marking PUBLISHED will redeliver; downstream must deduplicate by event and attempt. Scheduler recovers expired leases. Lease > confirm timeout plus margin, bounded per-claim work and tests for expired/stale owners. No exactly-once transport promise.

Queue acceptance should work during broker outage if DB/Problem are available. Preserve Phase 01 broker health information, but distinguish degraded delivery from inability to durably accept: liveness independent; document readiness policy, ensure actual gateway/deployment does not accidentally disable durable acceptance contrary to contract. Add configurable outbox backlog/age admission threshold returning 503 for new requests when safe local capacity exceeded; document conservative initial threshold and multi-instance approximation or enforce atomically if strict. Never silently drop messages or purge future consumer queues. Optional scheduler switch must default enabled outside tests; disabling intentionally requires operational visibility.

### 7.2 Result consumer and inbox

Manual ACK after committed DB transaction, never before. On duplicate eventId with matching canonical payload hash, ACK without state changes. Same eventId different payload is protocol conflict, quarantine/reject without reapplying; use normalized typed payload fingerprint and include event type. Distinct result IDs for same logical attempt still cannot overwrite terminal result. Lock aggregate and check attempt/status; write processed record, result, optional case results, status and canonical outbox atomically. Record accepted/no-op outcome for valid stale/duplicate cases. Unknown submission/attempt from impossible or stale message: define deterministic reject/no-op policy and test. Unknown submission ID => non-retryable protocol error, DLQ; wrong attempt on existing aggregate => stale no-op with metric. Concurrent duplicates use unique constraint/locking and re-read winning record on transaction collision. No partial data if a DB failure occurs.

Bound retry of transient DB/network errors (e.g. max 3 attempts in listener advice with short backoff, then reject without requeue to durable DLQ). Rollback transaction each failed attempt; invalid schemas and conflicts do not retry. Avoid tight requeue loops; never ACK a failed transaction. Confirm DLX/binding and DLQ behavior via real broker integration tests; document broker-specific dead-letter durability limitations and operational recovery. A future Phase 06 may replace this with stronger retry queue/redrive guarantees. Consumer concurrency and prefetch configurable, initial concurrency 1–2, prefetch 5–10; no unbounded in-memory work. Record metrics for rejected, duplicate, stale, conflicting, retry and DLQ. Test simulated consumer crash after commit before ACK by redelivery or equivalent deterministic integration test; report if actual process-kill test deferred.

### 7.3 Submission quota

Default 10 newly accepted submissions per authenticated user per UTC 60-second fixed window, configurable. Use shared PostgreSQL row with atomic conditional increment/upsert and DB-time window; transaction rollback on failed submission. At quota return 429 and Retry-After rounded up to next window. Explicitly document fixed-window burst allowance. No Redis dependency required for Submission Service; Redis global edge throttling is Phase 10. Protect against abusive invalid requests with bounded body, HTTP timeouts and gateway guardrails if already implemented; accepted-submission quota is not a complete DoS defense. Clean expired rate windows in bounded batches, not full-table scans; no cleanup before active window ends. Tests: simultaneous requests across service instances, threshold, rollover, independent users, duplicate idempotent replay not counted, failed insert not counted. No per-user IDs as metrics labels.

## 8. Detailed implementation tasks (all FULL_AI)

### BE-040 — Design Submission Database Schema
Dependencies: Phase 01 DB, Phase 03 metadata contract. Implement Section 3 migrations, checks, indexes, grants and ERD. Preserve existing migrations. Acceptance: clean migration + repeat migration succeed, runtime role cannot DDL/access unrelated DB, invalid rows rejected, no cross-service FKs.

### BE-041 — Entity, Repository, DTO and Mapper
Dependencies: BE-040. Implement typed domain enums/entities, owner-filtered repository methods and public/internal DTOs. Use explicit projections for history and no raw entity serialization. Acceptance: serialization tests verify no hidden data, code omitted by default, source byte hash stable, paginated query deterministic; no N+1 external lookup.

### BE-042 — Submit Code API
Dependencies: BE-041,045,046,047,049,050,053 (co-develop). Implement validation, idempotency, transaction, Location/202 and errors. Acceptance: real PostgreSQL row plus one outbox event after request, response before any grading, rollback both on injected failure, broker unavailable acceptance works under capacity guard, duplicate key concurrency produces one logical submission.

### BE-043 — Get Submission Details API
Dependencies: BE-041,046. Implement GET and owner-only source opt-in. Acceptance: own PENDING/terminal details correct, other owner and nonexistent 404, anonymous 401, no hidden fields/output, no-store.

### BE-044 — Submission History API
Dependencies: BE-041,046. Implement both history routes with validated filters, deterministic pagination and DTO projections. Acceptance: empty page, tie-break, page bounds, filters, archived problem history, user isolation and absence of source.

### BE-045 — Validate Language and Problem ID
Dependencies: Phase 03 internal metadata API. Implement typed bounded client using scoped machine credential. Acceptance: valid snapshot saved; unpublished problem 404; unsupported language 422; timeout/malformed metadata 503 and no row/job; changing problem after submission cannot change snapshot. Mock HTTP contract tests plus actual local integration if Phase 03 available.

### BE-046 — Submission Ownership Validation
Dependencies: Phase 02 security. Apply JWT validation at service as well as gateway policy; derive userId from verified sub, use owner predicates, separate internal machine auth for execution data, reject battleId until Phase 07. Acceptance: invalid signature/issuer/audience/expired token denied, ordinary JWT denied on internal route, wrong machine denied, correct attempt authorized, terminal execution data rejected, cross-owner source/history denied, no internal gateway exposure.

### BE-047 — Submission State Machine
Dependencies: BE-040,041. Implement Section 5 transitions, row locks and terminal invariants with injected Clock or DB time as appropriate. Acceptance: table-driven allowed/denied transitions, result before queue confirmation, late start, wrong attempt, parallel terminal messages cannot cause regression or two final results.

### BE-048 — RabbitMQ Producer Configuration
Dependencies: Phase 01 broker. Implement topology, typed event contracts, publisher confirms/returns, scoped credentials, health/metrics and bounded timeouts. Acceptance: real broker routes requested/evaluation/graded events to correct independent queues, persistent messages and durable topology verified, unroutable messages fail even if confirmed, invalid type rejected; no future worker consumption.

### BE-049 — Publish Submission Jobs
Dependencies: BE-045,047,048,050. Implement stable requested payload generation and publish adapter through outbox only. Acceptance: event references correct submission/attempt/pinned version, no source or secrets, messageId stable across retry, job queued status cannot overwrite final verdict. Document worker fetch contract.

### BE-050 — Transactional Outbox Pattern
Dependencies: BE-040,047,048. Implement atomic insert, leased relay, backoff, recovery, failed visibility and safe redrive procedure. Acceptance: DB rollback no orphan job, broker outage leaves retryable row, restart recovers lease, duplicate physical delivery retains event ID, two relays do not share live claim, stale lease cannot overwrite state, failed/unroutable not marked success. Verify no network publish under DB lock.

### BE-051 — Consume Evaluation Results
Dependencies: BE-047,048,050,052. Implement started/completed consumer, validation, persisted result and graded event atomic commit. Use test-only evaluator fixture, no fake production verdict. Acceptance: full submit -> real queue -> test worker -> result -> public detail, metrics validated, judged event emitted only after commit, SYSTEM_ERROR excluded, malformed message in DLQ, ACK after transaction.

### BE-052 — Idempotent Result Processing
Dependencies: BE-040,047,051 (co-develop). Implement inbox and aggregate idempotency, conflict handling and unique canonical event. Acceptance: repeated identical message, same attempt new event ID, conflicting duplicate, stale attempt, parallel delivery, crash/redelivery, transaction rollback all preserve single canonical verdict/event. Distinguish one logical event from physical duplicate publication.

### BE-053 — Submission Rate Limiting
Dependencies: BE-040,042 (co-develop). Implement transactional DB quota, source/body cap, Retry-After, bounded cleanup and operational guardrails. Acceptance: 11th new request rejected with default quota, concurrent replicas cannot exceed per-window cap, rollover works, duplicate replay/failed validation does not spend quota, invalid/large requests denied before queue insertion. Document limitations and future gateway throttling.

## 9. Configuration and local operations

Reuse Phase 01 environment naming and externalized secrets. Suggested new settings (adapt consistently; secrets never default to checked-in values):

| Setting | Default / purpose |
|---|---|
| `SUBMISSION_PROBLEM_BASE_URL` | local Problem Service URL :8082; fixed configured base, never user-supplied URL |
| `SUBMISSION_PROBLEM_SERVICE_TOKEN` | secret for outbound metadata API |
| `SUBMISSION_EVALUATION_TOKEN_HASH` | hash of inbound evaluation-only machine credential |
| `SUBMISSION_PROBLEM_CONNECT_TIMEOUT_MS`, `SUBMISSION_PROBLEM_READ_TIMEOUT_MS` | 1000, 2000 |
| `SUBMISSION_MAX_SOURCE_BYTES`, `SUBMISSION_MAX_REQUEST_BYTES` | 65536, 524288 |
| `SUBMISSION_RATE_LIMIT`, `SUBMISSION_RATE_WINDOW_SECONDS` | 10, 60 |
| `SUBMISSION_IDEMPOTENCY_RETENTION_HOURS` | 24 minimum |
| `SUBMISSION_OUTBOX_BATCH_SIZE`, `SUBMISSION_OUTBOX_POLL_MS` | 20, 500 |
| `SUBMISSION_OUTBOX_LEASE_SECONDS`, `SUBMISSION_CONFIRM_TIMEOUT_MS` | 30, 5000; validate actual per-claim work fits lease or renew/claim one at a time |
| `SUBMISSION_OUTBOX_MAX_ATTEMPTS` | 20; safe backoff and alert |
| `SUBMISSION_OUTBOX_MAX_BACKLOG`, `SUBMISSION_OUTBOX_MAX_AGE_SECONDS` | configurable conservative local guardrails, document values and semantics |
| `SUBMISSION_CONSUMER_CONCURRENCY`, `SUBMISSION_CONSUMER_PREFETCH` | 2, 5 |

Validate configuration on startup; document local setup for matching Phase 03 machine auth without exposing raw token in output. Keep migration and runtime DB credentials distinct. Never put source, token, raw broker payload or hidden test metadata into logs, tracing baggage, error messages or metrics. Add Actuator counters/timers for accepted/rejected submissions, outbox pending/failed/oldest age, publishing latency, result outcomes, API latency and broker/Problem dependency failures. Avoid high-cardinality labels. Keep management endpoints local/private, no public Swagger/internal API exposure. Add local OpenAPI examples and event contract files. No new external infrastructure required beyond Phase 01.

## 10. Test plan and definition of done

Use JUnit, Mockito where useful, Spring Security tests, Testcontainers PostgreSQL/RabbitMQ, HTTP stub for Problem metadata, and actual Phase 03 local smoke if available. Do not use H2 as substitute for PostgreSQL locks/JSONB/upsert. Test profile must not weaken production auth; use dedicated test credentials. Fixture worker runs only in tests and does not execute supplied code; it consumes requested events and sends deterministic synthetic result for test assertions, never in main runtime. No actual performance numbers from fixture.

| Test group | Mandatory verification |
|---|---|
| Schema | Migrations, constraints, database ownership, indexes, no destructive changes |
| API/security | JWT claims, role, 202/Location, validation, owner isolation, private execution data, routing, no source leaks |
| Metadata | Pinned version/difficulty/skills; archive/version update; unavailable Problem; no partial writes |
| Atomic acceptance | Submission + outbox + quota + key committed together; rollback; idempotency conflict/race |
| Outbox | Real RabbitMQ confirm/return; outage/restart; lease expiry; parallel relays; failed visibility; stable IDs |
| State/result | Real broker; started/completed, duplicate, conflicting/stale, wrong ordering; system error; invalid payload/DLQ |
| Rate limit | Parallel requests, window rollover, source byte cap, failed request/replay no charge |
| End-to-end | Authenticated request through gateway, real Problem metadata where available, durable job, test evaluator, result persisted, canonical grade available independently for future consumers |
| Observability | Safe errors/logs, no secret/source leakage, private health and backlog metrics |

Suggested commands (adapt to real root, scripts and Maven profiles):

```bash
./scripts/dev-up.sh
cd backend
./mvnw -pl submission-service -am clean verify
./mvnw -pl api-gateway -am test
./mvnw clean verify
```

If wrapper lives at root or integration tests use a dedicated profile, give exact working commands in report. Run migrations with existing documented procedure and actual infrastructure checks. Test broker outage with isolated containers/test profile, never stop shared user infrastructure unexpectedly. Verify no production fake worker or real Docker execution added. Check git diff and preserve unrelated files. All 14 tasks complete only when their acceptance criteria verified; if Docker/credentials/prior service unavailable, mark BLOCKED/PARTIAL and report exact commands/errors, do not call tests passed by inspection.

## 11. Deliverables and handover

- Runnable `submission-service` source and additive Liquibase changesets, ERD, public/internal API contracts and event schemas.
- RabbitMQ topology/bootstrap updates, gateway routes, environment example and secret setup documentation, automated tests.
- `docs/PHASE_04_IMPLEMENTATION_REPORT.md`: status per task, changed files, actual commands/results, decisions, limitations, cross-phase contracts and operational recovery steps.
- Preserve current frontend and future service skeletons; only topology/contract changes needed for Phase 05/07/13 are permitted. No fake data or benchmarks in production.

Checklist:

- [ ] BE-040 Database schema
- [ ] BE-041 Entities/repositories/DTOs
- [ ] BE-042 Submit API
- [ ] BE-043 Details API
- [ ] BE-044 History API
- [ ] BE-045 Metadata validation
- [ ] BE-046 Ownership and internal auth
- [ ] BE-047 State machine
- [ ] BE-048 RabbitMQ configuration
- [ ] BE-049 Job publication
- [ ] BE-050 Transactional outbox
- [ ] BE-051 Evaluation consumer
- [ ] BE-052 Idempotent result processing
- [ ] BE-053 Rate limiting

## 12. Copy-ready agent instruction

Act as a Senior Java Backend Engineer implementing MeetCode. Read this entire specification and the existing Phase 01–03 code/specs before making changes. Execution mode FULL_AI. Implement BE-040 through BE-053 autonomously, including all previously SELF tasks. Respect existing Java 21, Spring Boot, Maven, PostgreSQL, Liquibase, RabbitMQ, JWT and API conventions. Implement the durable submission pipeline, transactional outbox, idempotent result consumer, rate limits, secure internal execution-data API, immutable problem metadata snapshot and canonical graded event. Use real infrastructure integration tests and a test-only evaluator. Do not implement Docker execution, battle, AI or frontend features. Run relevant tests, fix failures, and report actual verified task status, exact commands, changed files and limitations. Do not stop after individual tasks. Do not fabricate results. Start Phase 04 now.

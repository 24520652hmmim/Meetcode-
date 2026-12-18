# Phase 07 Battle and matchmaking

Battle Service owns rooms, participants, deadlines and battle results in PostgreSQL. Redis holds waiting players and short-lived matching reservations. Submission Service owns code, acceptance time, pinned submission metadata and verdicts. Problem Service supplies the public problem snapshot. User Service supplies the authenticated player's current rating.

## Local configuration

1. Initialize the existing local stack, then run `./scripts/init-battle-env.sh` with the scoped environment files present. It provisions distinct credentials for both call directions. Each receiving service gets a hash. Each caller keeps its own secret.
2. Set `BATTLE_ENABLED=true` in `backend/battle-service/.env`. To use the Gateway, also set `BATTLE_ROUTES_ENABLED=true` in `backend/api-gateway/.env`. With the feature disabled in Battle, APIs return 404 after authentication.
3. Run `./scripts/reprovision.sh` on the local infrastructure to add the battle event exchange, audit binding and Battle graded DLQ policy. Existing request and result queue definitions stay in place. The existing local startup path also runs provisioning.
4. Rebuild and restart Battle, Submission and Gateway using the local README. The next local start applies Liquibase migrations for Battle and Submission. Run the existing migration profile before deploying runtime instances where migrations are disabled. The Problem catalog must contain a published problem. Actual verdicts require an active Evaluation worker.

Upgrade all Battle Service instances together when switching to the shared queue. The first queue operation merges the legacy language indexes into the shared rating index. Use `problem.languages` as the language selector. Historical responses can still contain the old battle-level `language` value. New battles leave that value null.

In deployed profiles use the private HTTPS URLs `BATTLE_USER_URL`, `BATTLE_PROBLEM_URL`, `BATTLE_SUBMISSION_URL` and `SUBMISSION_BATTLE_BASE_URL`. Internal HTTP endpoints are excluded from Gateway routes. Scope environments and keep the assessment code and credentials in their owning services.

## API

All product endpoints require a user JWT. Details and history are restricted to participants.

| Method | Path | Input or output |
| --- | --- | --- |
| POST | `/api/v1/battles/rooms` | No body required. Returns the room and its one-time-displayed invitation. |
| POST | `/api/v1/battles/rooms/join` | `{"invitation":"…"}` joins seat two and sets the active deadline |
| GET | `/api/v1/battles` | Participant history, `page` and `size`, newest participation first |
| GET | `/api/v1/battles/{id}` | State, participant IDs, pinned public problem, deadline and final result if available |
| POST | `/api/v1/battles/{id}/cancel` | Waiting participant cancels the room. Active participant concedes before deadline. |
| POST | `/api/v1/matchmaking` | No body required. Queues the account's server-read rating. |
| GET | `/api/v1/matchmaking` | `IDLE`, `QUEUED`, `RESERVED`, or `MATCHED` with the battle ID |
| DELETE | `/api/v1/matchmaking` | Removes a waiting entry. Reservations in progress return 409. |

Battle Service pins one published problem version for both players. Each player chooses a submission language from `problem.languages`. Submit through the existing `POST /api/v1/submissions` with `problemId`, `language`, `sourceCode` and `battleId`. The server verifies participant, state, pinned problem and whether it supports the chosen language. Submission enforces the deadline again inside the same transaction as acceptance. Solo submission requests keep the existing flow.

## Concurrency and result rules

New rooms and matches store public input, expected output and optional explanations with the pinned problem in the existing battle JSON. The active room displays that snapshot alongside the title, difficulty, skills, constraints and limits. History responses omit the sample payload. For older rooms with no stored examples, the UI uses public catalog examples only when the published version equals the battle version. Hidden judge artifacts stay in Problem Service.

- Invitations use 192 bits of randomness. Battle stores only the digest. Private rooms expire after five minutes by default. PostgreSQL row locking and seat uniqueness allow at most two participants. A partial unique index permits at most one active battle per user.
- Redis stores a shared rating sorted set, enqueue-time ordering, and reservation metadata. A bounded Lua operation widens the rating window according to both players' wait and atomically reserves both. PostgreSQL locks the match and user IDs during creation. After a crash, expired reservations check for the matching committed battle before removing the hold or restoring eligible players.
- An active battle defaults to 15 minutes. The deadline is persisted. A scheduler claims due battles in bounded batches. At cutoff, Submission takes the same per-battle database lock used by writers and seals acceptance. Battle may reconcile repeated snapshots until decisions are known.
- Judged winner selection starts after the deadline. It ranks accepted submissions by measured execution time, then server acceptance time, then measured memory usage. An exact tie between players or a fully settled battle with no pass draws. Pending submissions and missing measurements needed to rank the players keep the settlement open. The default settlement budget is 30 minutes after the deadline. Unresolved settlement at the cutoff is cancelled with no winner. An active concession still awards a forfeit to the other participant immediately.
- Battle consumes `submission.graded.v1` events from the `battle.graded.v1` queue. It reads source-free canonical metadata from Submission and checks the message against that response. It commits authenticated submission metadata and inbox deduplication before ACK. Deadline reconciliation also checks pending and system-result submissions from the authoritative snapshot.
- One database transaction transitions the battle, inserts its result, releases both participants and writes the outbox event. RabbitMQ receives `battle.finalized.v1` through confirmed publication. The audit queue retains events for seven days. This phase does not change ratings or add WebSockets.

## Implementation coverage

| IDs | Code and evidence |
| --- | --- |
| BE-086–089 | Battle migration, typed domain records, participant-scoped controller and stable history ordering |
| BE-090–091 | Hashed private invitations, room join lock, seat and participant constraints |
| [BE-092](BE-092-redis-matchmaking-queue.md) | Redis queue indexes, server rating read, enqueue, status and cancel |
| [BE-093](BE-093-rating-based-matching.md) | Configurable rating windows and wait policy |
| [BE-094](BE-094-atomic-matching.md) | Atomic reservation and recovery against persisted battles |
| [BE-095](BE-095-prevent-duplicate-matchmaking.md) | Unique waiting entries, holds and active participation |
| [BE-097](BE-097-battle-state-machine.md) | Battle states and guarded transitions |
| [BE-098](BE-098-timer.md) | Persisted deadlines and scheduler claims |
| [BE-099](BE-099-cancellation-timeout.md) | Expiry, concession, draw and settlement rules |
| [BE-100](BE-100-submission-integration.md) | Private admission and deadline checks |
| [BE-101](BE-101-consume-graded-events.md) | Dedicated RabbitMQ consumer, canonical ledger and inbox |
| [BE-102](BE-102-winner-rule.md) | Runtime, acceptance time and memory ranking |
| [BE-103](BE-103-concurrent-submissions.md) | Acceptance seal, simultaneous submissions and reversed grading order |
| [BE-104](BE-104-atomic-finalization.md) | Transactional result and outbox |

Production and test sources were compiled for the original Phase 07 handoff. The rating-only queue and winner-rule updates were reviewed statically. Tests, Liquibase migrations, RabbitMQ delivery and Docker runs remain pending for these updates.

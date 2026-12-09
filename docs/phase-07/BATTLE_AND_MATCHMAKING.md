# Phase 07 Battle and matchmaking

Battle Service owns rooms, participants, deadlines and battle results in PostgreSQL. Redis holds waiting players and short-lived matching reservations. Submission Service owns code, acceptance time, pinned submission metadata and verdicts. Problem Service supplies the public problem snapshot. User Service supplies the authenticated player's current rating.

## Local configuration

1. Initialize the existing local stack, then run `./scripts/init-battle-env.sh` with the scoped environment files present. It provisions distinct credentials for both call directions. Each receiving service gets a hash. Each caller keeps its own secret.
2. Set `BATTLE_ENABLED=true` in `backend/battle-service/.env`. To use the Gateway, also set `BATTLE_ROUTES_ENABLED=true` in `backend/api-gateway/.env`. With the feature disabled in Battle, APIs return 404 after authentication.
3. Run `./scripts/reprovision.sh` on the local infrastructure to add the battle event exchange, audit binding and Battle graded DLQ policy. Existing request and result queue definitions stay in place. The existing local startup path also runs provisioning.
4. Rebuild and restart Battle, Submission and Gateway using the local README. The next local start applies additive Liquibase migrations for Battle and Submission. Run the existing migration profile before deploying runtime instances where migrations are disabled. The Problem catalog must contain a published problem for the selected language. Actual verdicts require an active Evaluation worker.

In deployed profiles use the private HTTPS URLs `BATTLE_USER_URL`, `BATTLE_PROBLEM_URL`, `BATTLE_SUBMISSION_URL` and `SUBMISSION_BATTLE_BASE_URL`. Internal HTTP endpoints are excluded from Gateway routes. Scope environments and keep the assessment code and credentials in their owning services.

## API

All product endpoints require a user JWT. Details and history are restricted to participants.

| Method | Path | Input or output |
| --- | --- | --- |
| POST | `/api/v1/battles/rooms` | `{"language":"PYTHON"}` returns the room and its one-time-displayed invitation |
| POST | `/api/v1/battles/rooms/join` | `{"invitation":"…"}` joins seat two and sets the active deadline |
| GET | `/api/v1/battles` | Participant history, `page` and `size`, newest participation first |
| GET | `/api/v1/battles/{id}` | State, participant IDs, pinned public problem, deadline and final result if available |
| POST | `/api/v1/battles/{id}/cancel` | Waiting participant cancels the room. Active participant concedes before deadline. |
| POST | `/api/v1/matchmaking` | `{"language":"PYTHON"}` queues the account's server-read rating |
| GET | `/api/v1/matchmaking` | `IDLE`, `QUEUED`, `RESERVED`, or `MATCHED` with the battle ID |
| DELETE | `/api/v1/matchmaking` | Removes a waiting entry. Reservations in progress return 409. |

Submit through the existing `POST /api/v1/submissions` with `problemId`, `language`, `sourceCode` and `battleId`. The server verifies participant, state, pinned problem and language. Submission enforces the deadline again inside the same transaction as acceptance. Solo submission requests keep the existing flow.

## Concurrency and result rules

- Invitations use 192 bits of randomness. Battle stores only the digest. Private rooms expire after five minutes by default. PostgreSQL row locking and seat uniqueness allow at most two participants. A partial unique index permits at most one active battle per user.
- Redis stores per-language rating sorted sets, enqueue-time ordering, and reservation metadata. A bounded Lua operation widens the rating window according to both players' wait and atomically reserves both. PostgreSQL locks the match and user IDs during creation. After a crash, expired reservations check for the matching committed battle before removing the hold or restoring eligible players.
- An active battle defaults to 15 minutes. The deadline is persisted. A scheduler claims due battles in bounded batches. At cutoff, Submission takes the same per-battle database lock used by writers and seals acceptance. Battle may reconcile repeated snapshots until decisions are known.
- Winner selection starts after the deadline. It sorts by server acceptance time and then by canonical submission UUID. An earlier nonterminal submission blocks a later pass. A pass wins once all earlier submissions are resolved; a fully settled battle with no pass draws. An unresolved settlement at the configured cutoff is cancelled with no winner. The default settlement budget is 30 minutes after the deadline. An active concession awards a forfeit to the other participant. An already-authorized submission that was in flight at concession can still be recorded before the scheduled deadline, but cannot change the final outcome.
- Battle consumes the existing `submission.graded.v1` queue. It reads source-free canonical metadata from Submission and checks the message against that response. It commits authenticated submission metadata and inbox deduplication before ACK. Deadline reconciliation also checks pending and system-result submissions from the authoritative snapshot.
- One database transaction transitions the battle, inserts its result, releases both participants and writes the outbox event. RabbitMQ receives `battle.finalized.v1` through confirmed publication. The audit queue retains events for seven days. This phase does not change ratings or add WebSockets.

## Implementation coverage

| IDs | Code and evidence |
| --- | --- |
| BE-086–089 | Battle migration, typed domain records, participant-scoped controller and stable history ordering |
| BE-090–091 | Hashed private invitations, room join lock, seat and participant constraints |
| BE-092–096 | `matchmaking.lua`, `MatchQueue`, server rating read, atomic reserve/restore, pinned problem selection |
| BE-097–099 | Battle states, persisted deadlines, expiry, concession, draw and settlement rules |
| BE-100–101 | Private machine admission and source-free ledger API, battle graded listener and inbox |
| BE-102–104 | `BattleWinner`, acceptance seal, simultaneous-acceptance/order fixtures, atomic finalization and outbox |

Production and test sources were compiled. Tests, Liquibase migrations, RabbitMQ delivery and Docker runs were not executed for this handoff. The added Testcontainers fixtures use isolated PostgreSQL and Redis, alongside the Submission integration fixture and graded listener tests. Runtime acceptance remains pending.

# Phase 13 Skill profiles and practice recommendations

## Local setup

Start with the [local infrastructure and authentication setup](../../README.md#1-initialize-configuration-and-start-infrastructure). For an existing environment, run `./scripts/init-problem-machine-env.sh` to provision the scoped Recommendation-to-Problem credential, then `./scripts/reprovision.sh` to install the Recommendation DLQ and policy. The local profile applies Recommendation's Liquibase migration on startup. Outside local development, run the service's migration profile with the migrator credential before starting its runtime replica.

| File | Settings |
| --- | --- |
| `backend/api-gateway/.env` | `RECOMMENDATION_ROUTES_ENABLED=true` |
| `backend/recommendation-service/.env` | `RECOMMENDATION_ENABLED=true`. Keep the provisioned `RECOMMENDATION_PROBLEM_SERVICE_TOKEN`. |
| `backend/recommendation-service/.env` for Gemini | `RECOMMENDATION_GEMINI_ENABLED=true`, `GEMINI_API_KEY=<your key>`, optional `GEMINI_MODEL` |

Keep the key in the ignored service-owned env file or your secrets manager. Gemini is optional and off by default. The default configured model is [`gemini-3.5-flash-lite`](https://aistudio.google.com/docs/models/gemini-3.5-flash-lite). Rebuild and restart Gateway, Problem Service and Recommendation Service. Keep a seeded published problem catalog available. An empty or fully solved catalog can legitimately produce an empty recommendation list.

## API and frontend mapping

All product routes use a bearer JWT. Account IDs come from the token subject. Sensitive responses use `Cache-Control: no-store`. Gateway exposes the five routes below and keeps the Problem Service internal endpoints private.

| Method and path | Response and client use |
| --- | --- |
| `GET /api/v1/users/me/skills` | Profile version, scoring version and three skill groups. Use `solvedCount` for the distinct solved badge. A skill with state `UNKNOWN` has no mastery score. |
| `POST /api/v1/users/me/recommendations/refresh` | `202` and `runId`. Optional body `{"skillIds":["array"],"difficulty":"EASY"}`. A request can reuse the current run. |
| `GET /api/v1/users/me/recommendations/runs/{id}` | Poll the caller's run for `PENDING`, `RUNNING`, `READY`, `FAILED`, or `STALE`. Another user's run returns `404`. |
| `GET /api/v1/users/me/recommendations?limit=10` | Latest eligible results, `RULE_BASED` or `AI_RERANKED`, generation/expiration times and stale state. `EMPTY` means the user has never requested a run. |
| `POST /api/v1/users/me/recommendations/feedback` | `204` with `{eventId,runId,problemId,type}`. Type is `CLICKED`, `DISMISSED`, or `COMPLETED`. Reuse the same event ID on retry. Feedback records interaction only. |

Call refresh for an empty or stale profile, poll the run endpoint and retrieve the latest snapshot on `READY`. Keep existing eligible cards while refreshing. Display the API's plain-text reason and source. Frontend code is unchanged. The local Recommendation OpenAPI document is available from the service on port `8086` when API docs are enabled.

## Evidence, score and catalog eligibility

Problem Service owns stable skill IDs and the `FUNDAMENTAL`, `INTERMEDIATE` and `ADVANCED` tiers. Difficulty (`EASY`, `MEDIUM`, `HARD`) is a separate property. Recommendation groups the current active taxonomy from `GET /api/v1/skills` and keeps evidence keyed by historical skill IDs. An inactive skill remains in stored evidence and leaves the current display.

Submission Service's existing `submission.graded.v1` is bound from `submission.events` to `recommendation.graded.v1`. A schema-v1 JSON message has `eventId`, `submissionId`, `userId`, `problemId`, `problemVersion`, `verdict`, `difficulty`, `skillIds`, `submittedAt`, and `gradedAt` plus `schemaVersion`. The message ID equals `eventId`. The canonical outbox excludes system failures, code and test data. The consumer validates metadata and payload, commits inbox/progress/evidence/version in one transaction, then ACKs. A replay with the same semantic submission does not increase counts. A conflicting identity is rejected. Transient data errors are retried, and rejected deliveries go to `recommendation.graded.dlq.v1`.

For each affected user and problem, evidence is rebuilt from the inbox. The first accepted submission is ordered by server acceptance time and submission ID. Its immutable skill tags and difficulty determine distinct solves and solved difficulty mix. Attempts and last activity use the tags and acceptance timestamps on each canonical submission. Other services' databases are never queried directly.

For attempted problems `A`, distinct solves `S`, and first-solve difficulty counts `E/M/H`, mastery is `round(100 × (0.5 × S/A + 0.5 × min(1,(E+2M+3H)/20)) × min(1,A/10))`. `A=0` leaves mastery null and confidence zero. The worker ranks gaps using mastery, confidence and recency, then balances difficulty and skill diversity. Cold starts use beginner-oriented rules and optional user goals. No Gemini call is needed for cold start.

The machine-authenticated candidate API returns published metadata in bounded pages. `POST /internal/v1/problems/recommendation-candidates/validate` accepts at most 50 IDs and reads their current published metadata. Recommendation filters the canonical solved set and revalidates the pinned versions both during ranking and before serving results. A catalog failure during read returns `503` so outdated candidates are not presented. Redis caches the stored ranking by user, run, profile, catalog and algorithm versions. PostgreSQL remains authoritative. The catalog fingerprint covers the queried candidate pages. Direct eligibility checks handle archives and version changes rather than relying on global catalog invalidation.

## Jobs, Gemini and operations

A DB work queue allows one active run per user. Refreshes are limited over a rolling 24-hour window and coalesced briefly after generation. The worker claims with `SKIP LOCKED`, fences results by lease token, retries temporary catalog failures and marks superseded profile versions stale. Generation only runs after a refresh. New evidence invalidates the old version and the client can request a new one. Stored snapshots expire after 24 hours.

Gemini only sees bounded aggregate skill evidence and up to 20 candidate IDs, difficulty values and skill IDs. The app sends no learner identity, code, title, test cases or evaluation artifact. Structured JSON is checked for allowlisted IDs, duplicates, skill association and safe reason codes. Approved codes map to server-owned explanations. Missing candidates are filled from deterministic scoring. Disabled Gemini, missing credentials, provider failure, invalid output and exhausted call quota fall back to rules. The app does not store prompts or raw responses. [Gemini structured outputs](https://ai.google.dev/gemini-api/docs/structured-output)

| Setting | Default |
| --- | --- |
| `RECOMMENDATION_REFRESHES_PER_DAY` | 5 per account in a rolling 24-hour window |
| `RECOMMENDATION_MODEL_CALLS_PER_DAY` | 100 globally per UTC day, counted before sending |
| `RECOMMENDATION_CONSUMER_ENABLED` | `true` when Recommendation is enabled |
| `RECOMMENDATION_ACTUATOR_EXPOSURE` | `health`. Enable `health,metrics` for direct, admin-authenticated access on the service, outside Gateway. |
| `GEMINI_INPUT_MICROS_PER_MILLION`, `GEMINI_OUTPUT_MICROS_PER_MILLION` | `0` until configured to applicable USD micro-rates. Estimates are based on reported token counts. |

To inspect a DLQ message, identify its event/submission ID, fix the underlying issue, then replay the canonical payload to the original exchange and routing key with the original headers. Identical replay is safe. Investigate mismatched identities with Submission Service. Keep provider telemetry restricted and report actual billable spend from Google rather than treating a missing configured rate as zero cost. Disable `RECOMMENDATION_GEMINI_ENABLED` to return to rule-only generation.

## Verification and rollout

| Tasks | Implementation and evidence |
| --- | --- |
| BE-167–173 | Existing Problem taxonomy, [schema](../../backend/recommendation-service/src/main/resources/db/changelog/changes/002-skills-recommendations.sql), validated canonical consumer, deterministic evidence and score. |
| BE-174–179 | Skill API, confidence/recency gap ranking, authenticated catalog lookup, solved filtering and deterministic cold start. |
| BE-180–189 | Gemini adapter, structured result validation, lease-fenced queue, snapshots, owned API, Redis and rule fallback. |
| BE-190–192 | Idempotent feedback, data minimization, call budget and operational meters. Observe `meetcode.recommendation.generation`, `projection.lag`, `gemini.latency`, `gemini.tokens`, `gemini.estimated.cost.micros`, `fallback` and `cache`. |
| BE-193–194 | [Fixed synthetic ranking fixtures](../../backend/recommendation-service/src/test/java/com/meetcode/recommendation/service/RankingFixturesTest.java) and [isolated integration flow](../../backend/recommendation-service/src/test/java/com/meetcode/recommendation/RecommendationFlowIT.java). The provider in these tests is simulated. |
| BE-195–196 | API mapping and runbook in this document. Collect actual measurements before enabling Gemini for real users. Performance and relevance numbers are pending. |

For rollout, start rule-only. Evaluate the same fixed profiles and published pools with and without Gemini. Record eligible and unsolved results at 10, duplicates, target-skill coverage, difficulty fit, variety and human relevance judgments with sample size. Capture p50/p95 generation and model latency, fallback rate, cache hit rate and tokens per completed run. The fixtures check correctness properties and do not establish model relevance. No tests, external calls or benchmark runs were performed for this handoff.

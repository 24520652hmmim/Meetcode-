# Submission API

All public routes require valid RS256 USER/ADMIN access JWT independently at Gateway and Submission Service. Identity is verified sub UUID only. ADMIN has no ownership bypass. Common ApiResponse/PageResponse, request IDs and UTC timestamps retained. Unknown request fields and trailing JSON tokens are rejected.

| Method | Path | Contract |
|---|---|---|
| POST | /api/v1/submissions | JSON {problemId,language,sourceCode,battleId?}; 202 + Location after durable commit |
| GET | /api/v1/submissions/{uuid} | Owner only, other owner/nonexistent404; includeSource=false by default |
| GET | /api/v1/users/me/submissions | Own history; optional problemId/language/status/page/size |
| GET | /api/v1/problems/{problemId}/submissions | Own history for problem; language/status/page/size |
| GET | /internal/v1/submissions/{uuid}/execution-data?attemptId={uuid} | Evaluation-only machine credential; nonterminal matching attempt; no-store |

All detail/history responses use no-store. Source is only in owner detail when includeSource=true and protected execution data. No internal attempt IDs in public data; no raw logs, artifacts, hidden rows or per-case identifiers. History selects explicit SQL projection without source; no per-row Problem call. Count/page and detail/result reads use repeatable-read snapshots to avoid mixed concurrent status/result views. Fixed sort submittedAt DESC,id DESC; page0/size20, maximum100, unsupported queries/sorts400. Existing history survives Problem archive.

Source is preserved exactly, including line endings, nonblank valid Unicode, no NUL, max65536 UTF-8 bytes. Body cap524288 bytes covers declared and chunked requests at Gateway and service. Source is never judged safe or executed here. Language enum PYTHON/CPP/JAVA; valid but disabled language422. Non-null battleId422 BATTLE_SUBMISSIONS_NOT_ENABLED. Source/body oversized413, wrong media415. Only the optional battleId field is reserved; client user/status/attempt/verdict/version/skills are rejected.

Idempotency-Key is optional, 1..128 visible ASCII bytes (33..126), scoped to verified user. Fingerprint covers exact problem ID, language, source SHA and battle ID; actual Phase03 UUID IDs are canonicalized lowercase while other opaque IDs remain strings. Matching replay returns original PENDING acceptance/time/Location even if now graded or metadata service is down. Different content409. Fast replay precedes metadata/quota; short per-key advisory transaction lock + unique PK handles races after metadata resolution. No key means independent submission. Keys retained indefinitely currently (configured minimum retention24h, no purge job). A request that races before a winner is committed may still observe a temporary metadata failure; committed replays do not need upstream access.

New requests resolve fixed-base Problem internal metadata with a dedicated submission credential and bounded timeouts/body size. Version/difficulty/skill IDs/languages/limits are validated and pinned. No latest-version refresh at evaluation. Archive after observed metadata may race acceptance; there is no Mongo/Postgres distributed transaction. Missing/unpublished metadata404, unsupported language422, malformed/unavailable dependency503 without row/outbox. Acceptance transaction consumes shared quota and inserts submission + optional key + requested outbox atomically. It never publishes RabbitMQ under lock.

Default quota: ten new durable accepts per user per UTC60s DB-time fixed window; replay and failed transaction do not spend quota. 429 + rounded Retry-After; bursts can cross a window boundary. New admission rejects503 if observed unpublished backlog>=10000 or oldest age>3600s. These admission checks are conservative multi-instance approximations; quota itself is atomic. Accepted quota is not a complete invalid-request/edge DoS defense.

Internal Evaluation token is distinct from the credential used to read Problem metadata. Missing hash disables access. USER/ADMIN JWT and other caller tokens are not accepted. Private peer and TLS enforced outside local/test; no forwarded identity trust. Attempt mismatch404, terminal attempt409 SUBMISSION_ALREADY_TERMINAL. A terminal result racing a source fetch may complete after the read observation; workers must treat later terminal jobs as no-op. No automatic retry attempt/rejudge/cancellation or broad reconciliation API is supplied.

Frontend adapter work is documented only: send Bearer, optional Idempotency-Key, expect202 and poll Location; do not interpret acceptance as verdict. No frontend file was changed. Gateway paths are exact/method-aware and preserve User, Problem, Recommendation and Submission ownership. Internal/Swagger/downstream management routes are never exposed by catch-all.

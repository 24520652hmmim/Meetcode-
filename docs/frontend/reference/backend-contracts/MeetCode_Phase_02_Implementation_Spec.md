# MeetCode — Phase 02: User Service & Authentication

**Type:** Implementation specification for AI coding agents  
**Milestone:** M1 — Basic Backend  
**Task range:** BE-015–BE-027 (13 tasks)  
**Prerequisite:** Phase 01 (BE-001–BE-014) verified  
**Status:** Planned, not implemented or tested by this document  
**Project name:** MeetCode (formerly Zeetcode)

## 1. Objective, execution modes and repository safety

Implement the User Service for MeetCode, a Java competitive programming platform with asynchronous judging, real-time 1v1 battles and personalized AI recommendations. Deliver registration, login, profile management, short-lived JWT access tokens, secure refresh sessions, role-based access, cross-service JWT validation and the initial rating read model.

This specification expands the original Phase 02 roadmap and retains all 13 task IDs and ownership assignments. It is based on the previous backend architecture and Phase 01 implementation specification, not on a verified checkout of the current Java codebase.

### Execution modes

- `DEFAULT`: AI implements BE-015, BE-016, BE-017, BE-018, BE-019 and BE-026; SELF tasks BE-020–025 and BE-027 remain reserved for the developer. AI may explain, review and create non-executable contracts for SELF tasks but must not implement them without explicit permission.
- `FULL_AI`: only when the developer explicitly selects this mode, the agent may implement all 13 tasks autonomously, including security and tests. Work in dependency order, resolve errors, and do not pause for approval between individual tasks. Do not implement later phases.
- In DEFAULT mode, implement registration/profile domain operations and their tests without exposing unprotected profile or admin endpoints. Keep production User routes disabled until BE-020–025 pass. Do not add a dummy authentication bypass or accept an arbitrary user ID to unblock development. Mark gated endpoint acceptance criteria pending rather than claiming completion. BE-026 public read routes are also gated.

### Mandatory preflight and rename

1. Inspect the actual repository, working tree, Java reactor, Phase 01 report, local scripts, OpenAPI and legacy frontend contract. Confirm Phase 01 health and build; record the baseline. If Phase 01 is missing or blocked, report it and proceed only with independent work; do not silently rebuild unrelated infrastructure.
2. Use **MeetCode** in new docs, README branding, OpenAPI titles and new user-facing strings. A fresh installation may use `com.meetcode`, `meetcode-backend`, `meetcode_user` and `meetcode:` namespaces consistently. Existing installations must retain their actual Maven coordinates, packages, DB names, migration history, Compose project/volume identity, token issuer and infrastructure variable names unless an explicit, tested migration is authorized. Document legacy-name mappings in the report. A cosmetic rename must not lose existing data or invalidate tokens accidentally.
3. Reuse Java 21, Maven Wrapper, pinned compatible Boot/Cloud/springdoc versions and Phase 01 common response/config conventions. Do not upgrade dependency families merely to implement auth.
4. Preserve the legacy Node.js backend, frontend and unrelated uncommitted changes. Do not reset Git history, delete volumes, edit applied Liquibase changesets, push or deploy. Keep frontend changes out of this backend phase; document any required adapter changes.

### Non-goals

Problem CRUD, judge, RabbitMQ submission jobs, matchmaking, WebSocket auth, actual Elo calculation, rating updates from battle events, leaderboards, recommendation skill analytics, external OAuth/Keycloak, MFA, password reset, email verification, social login and production deployment. No fake battle or AI records. Document absent account recovery and email verification as limitations before public launch.

## 2. Architecture and ownership

```text
React Client
   | HTTPS REST (Bearer access token / HttpOnly refresh cookie)
API Gateway :8080
   | exact User routes
User Service :8081 ---- PostgreSQL (User-owned DB)
   | signs RS256 access tokens with private key
   +---- trusted public key configuration ---- Gateway / protected REST services
```

User Service owns identities, password hashes, roles, refresh sessions and rating history. Other services do not connect to its DB. Only User Service has the private signing key; Gateway and downstream services independently verify bearer tokens using configured public keys. Phase 02 does not introduce a third-party identity provider. The gateway is not the sole authorization boundary.

### Proposed module layout (adapt to existing Phase 01 conventions)

```text
backend/user-service/src/main/java/com/meetcode/user/
  config/                 # typed settings, security, key loading
  controller/             # AuthController, UserController
  service/                # Registration, Profile, Authentication, Refresh, RatingRead
  domain/                 # User, Role, UserStatus, RefreshToken, RatingHistory
  repository/
  dto/request/
  dto/response/
  mapper/
  security/               # JWT issuer, validators, principal, cookie/CSRF policy
  exception/
backend/user-service/src/main/resources/db/changelog/
  db.changelog-master.yaml
  changes/                # append-only phase-02 migrations
backend/user-service/src/test/java/...
backend/api-gateway/...
docs/phase-02/
  API_CONTRACT.md
  SECURITY_DESIGN.md
  IMPLEMENTATION_REPORT.md
  TASK_CHECKLIST.md
```

Keep domain entities and repositories out of `common`. Share only wire contracts or narrowly scoped JWT validation helpers without servlet dependencies in reactive Gateway. Use constructor injection and transactional service boundaries; no controller business logic.

## 3. Database contract

Use the User-owned PostgreSQL database provisioned in Phase 01. Use `timestamptz` with UTC instants; UUID IDs generated server-side. Add new ordered Liquibase changesets and preserve existing checksum history. Runtime DB role uses DML only; migration role owns DDL and tracking metadata. Keep `ddl-auto=validate`.

| Table | Columns and constraints |
|---|---|
| `users` | `id UUID PK`, `username VARCHAR(32) NOT NULL UNIQUE`, `email VARCHAR(254) NOT NULL UNIQUE`, `password_hash VARCHAR(255) NOT NULL`, `display_name VARCHAR(80) NOT NULL`, `status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE','DISABLED'))`, `rating INTEGER NOT NULL DEFAULT 1200 CHECK (rating >= 0)`, `created_at`, `updated_at`, `version BIGINT NOT NULL DEFAULT 0` |
| `roles` | `id SMALLINT PK`, `name VARCHAR(32) NOT NULL UNIQUE` (seed USER, ADMIN only) |
| `user_roles` | `user_id UUID FK users`, `role_id SMALLINT FK roles`, composite PK (`user_id`,`role_id`) |
| `refresh_tokens` | `id UUID PK`, `user_id UUID FK users`, `token_hash CHAR(64) NOT NULL UNIQUE`, `family_id UUID NOT NULL`, `created_at`, `expires_at`, `family_expires_at`, `revoked_at` nullable, `replaced_by UUID` nullable self-FK, `revocation_reason VARCHAR(32)` nullable |
| `rating_histories` | `id UUID PK`, `user_id UUID FK users`, `battle_id UUID NOT NULL`, `old_rating INTEGER NOT NULL`, `new_rating INTEGER NOT NULL`, `created_at`, `UNIQUE(user_id,battle_id)`, nonnegative ratings |

Normalize username to lowercase ASCII and email to trimmed lowercase using Locale.ROOT; enforce canonical values at service boundary and database constraints/indexes. Treat email lowercase as an explicit application identity policy. Username pattern `[a-z0-9_]{3,32}`; display name 1–80 trimmed characters. Never trim or silently transform password. Keep username/email immutable in Phase 02; profile PATCH changes display name only. Do not allow hard deletion or cascade removal of audit history. `battle_id` is an external ID, not a cross-service foreign key.

Indexes: unique username/email/hash; `(user_id, created_at DESC, id DESC)` and `(family_id)` on refresh tokens; `(expires_at)` for cleanup; `(user_id, created_at DESC, id DESC)` on rating history. Retain revoked token hashes until the family expires (plus configurable audit retention) for replay detection; cleanup is bounded and optional only after semantics are tested. Do not store raw refresh tokens, JWTs, passwords or private keys in any DB table. Seed only role names; no default admin password. Any local admin provisioning must be explicitly invoked using securely supplied credentials and disabled outside local/test.

## 4. REST API contract

Reuse Phase 01 `ApiResponse<T>`, error codes, request ID, timestamp and `PageResponse<T>`; no entity serialization. Use HTTP status, not a 200 envelope for failures. `204` has no body. Add schemas and documented examples to local OpenAPI.

| Method and path | Auth | Success | Purpose |
|---|---|---|---|
| POST `/api/v1/auth/register` | Public | 201 | Create account; no automatic login |
| POST `/api/v1/auth/login` | Public | 200 | Verify credentials; issue access JWT + cookie |
| POST `/api/v1/auth/refresh` | Refresh cookie + CSRF defense | 200 | Rotate refresh session, issue new access JWT |
| POST `/api/v1/auth/logout` | Refresh cookie + CSRF defense | 204 | Revoke current refresh family and clear cookie; idempotent |
| GET `/api/v1/users/me` | Bearer | 200 | Private own profile |
| PATCH `/api/v1/users/me` | Bearer | 200 | Update allowed own profile fields |
| GET `/api/v1/users/{userId}` | Bearer | 200 | Public-facing subset for another user |
| GET `/api/v1/users/{userId}/rating-history?page=0&size=20` | Bearer | 200 | Paginated rating history |

Do not enable a broad `/api/v1/users/**` route. Preserve exact ownership for `/users/me/submissions`, `/users/me/battles`, `/users/me/skills` and `/users/me/recommendations/**`. They belong to later services. No public route for `/internal/**`, downstream Actuator or Swagger. `/api/v1/leaderboard` is deferred to Phase 09.

### Registration

```json
{"username":"codelearner","email":"learner@example.test","password":"example-long-password","displayName":"Code Learner"}
```

Return 201 `data` with `id`, `username`, `displayName`, `rating`, `createdAt` (own email may be included for the authenticated owner later). No role input. Duplicate canonical username/email: 409 `USER_ALREADY_EXISTS` with a generic message; do not expose database details. Validate all fields, reject unknown/mass-assignment fields on security-sensitive requests. Use a transaction for user + default role. A database unique constraint must handle concurrent duplicate requests; pre-check alone is insufficient.

### Login and refresh

Login input `{"identifier":"codelearner","password":"example-long-password"}`; identifier is normalized email or username. Return `data`:

```json
{"accessToken":"<signed-jwt>","tokenType":"Bearer","expiresIn":900,"user":{"id":"<uuid>","username":"codelearner","displayName":"Code Learner","rating":1200}}
```

Raw refresh token only via `Set-Cookie`; never in JSON. Refresh and logout have no token in request body. Mark token-bearing responses `Cache-Control: no-store`. Invalid user, password or disabled account returns generic 401 `INVALID_CREDENTIALS`; invalid/replayed/expired refresh returns generic 401 `INVALID_REFRESH_TOKEN` with cookie cleared. No diagnostic oracle to callers. Use 403 `ACCESS_DENIED` for valid identity without permission; 400 `VALIDATION_ERROR`, 404 `USER_NOT_FOUND`, 429 `RATE_LIMITED` where enabled, 500 generic errors. Reuse existing common error names if Phase 01 chose equivalents and document mapping.

### Profiles and rating history

`GET /me`: id, username, email, displayName, rating, roles, createdAt, updatedAt; never return password hash, token hash or token history. `PATCH /me` accepts `{"displayName":"New name"}` only; derive ID from verified `sub`. Reject attempts to patch role, rating, email, password, ID or status. `GET /{userId}` returns only id, username, displayName, rating, createdAt for active users; no email/roles/session details. History uses zero-based page, default size 20, max 100, fixed order `createdAt DESC, id DESC`; invalid bounds 400; empty history 200. New accounts have rating 1200 and no fake history rows. No public rating mutation endpoint.

## 5. Security design

### Access JWT

Use Spring Security OAuth2 Resource Server and its supported JWT decoder, not homegrown parsing or signature cryptography. User Service uses a maintained JWT encoder with an RSA key pair (at least 2048 bits), RS256 allowlist and a configured key ID. Claims: `iss`, `sub` (UUID), `aud` (shared MeetCode API audience), `iat`, `exp`, `jti`, `roles` (USER/ADMIN); optional `nbf` if used. Never put secrets or email/password into JWT. Default access TTL 15 minutes, clock skew 30 seconds, configurable bounded values. Verify algorithm, signature, issuer, audience, expiry, not-before if present, required claims and subject format. Missing/invalid bearer on protected routes returns 401; insufficient authority returns 403. Map role values consistently to `ROLE_USER`/`ROLE_ADMIN`. A shared audience is the proposed internal API trust domain; no claim that this isolates service-specific scopes.

Use local key generation script with restrictive file permissions, never overwrite existing keys. Public key supplied via trusted mounted file/config to validators; private key only User Service. No committed PEMs, no key generation on each restart, no symmetric secret shared among services, no arbitrary `jku` URL trust. Document key ID/rotation with overlapping trusted keys or a coordinated rotation and token invalidation strategy; automated rotation is not required in Phase 02. If Phase 01 already defines a compatible issuer/audience, retain it. Use injected `Clock` in token logic/tests.

### Password handling

Use Spring `BCryptPasswordEncoder`, configurable cost default 12 (measure local cost, do not claim benchmark). Minimum 12 characters, maximum 72 UTF-8 bytes to avoid BCrypt truncation; allow passphrases and Unicode without silent truncation, do not trim. No raw passwords in logs, exception details, entity `toString`, metrics or DTO responses. Registration hashes once; login uses `matches`. For nonexistent identifiers use a precomputed dummy BCrypt hash to reduce timing leakage. Disabled account rejects login and refresh. No public admin provisioning or roles input. Use bounded local auth throttling for login/register/refresh (configurable per IP/account with trusted proxy policy; no spoofed forwarded headers), return 429 + Retry-After. Distributed rate limiting is deferred to Phase 10; document local limiter limitations and avoid unbounded in-memory maps.

### Refresh session and cookie

Generate 32 random bytes using `SecureRandom`, base64url without padding. Store only SHA-256 digest of the high-entropy token, unique indexed. On login create a fresh family; default absolute family lifetime 7 days. Each replacement inherits the same absolute deadline; no endless sliding session. Refresh cookie `meetcode_refresh`, `HttpOnly`, `Secure` in HTTPS/nonlocal profiles, `SameSite=Lax`, `Path=/api/v1/auth`, host-only (omit Domain), `Max-Age` bounded by remaining lifetime. Explicit local HTTP exception only. Clear using matching Path/Domain/Secure policy and Max-Age=0. Do not use localStorage for refresh; recommend access JWT in frontend memory, with refresh on reload. HttpOnly limits token theft via JS but does not prevent XSS actions.

Cookie-authenticated refresh/logout and login/register browser requests require explicit CSRF defense. Proposed same-site deployment: strict Origin allowlist for browser auth mutation requests, reject missing/untrusted Origin for cookie routes, credentialed CORS only for configured frontend origins, no wildcard, no GET side effects. Require JSON content type on login/register and validate Origin for browser use; use a documented trusted CLI/test origin. If actual deployment is cross-site, design a CSRF token flow and cookie policy explicitly before changing SameSite to None. Never disable CSRF globally without explaining bearer-only routes vs cookie endpoints and testing cross-origin rejection. Gateway and User Service must agree on allowed origins; gateway must preserve `Set-Cookie` and avoid logging tokens. TLS required outside local dev.

### Atomic rotation and replay policy

- Find token by digest. Serialize operations on the family through a stable locked family root row (or equivalent transaction lock with documented implementation); reread the token under lock. Login creates root row with `family_id=id`. All rotation/revocation paths use the same lock order.
- If active, not expired, and account active: within one DB transaction revoke old token, insert successor, link `replaced_by`, return new access JWT and successor cookie only after commit. Use bounded lock timeout and handle rollback safely.
- If a rotated token is replayed while its family is still valid, revoke all active tokens in that family. Ensure this revocation commits even though API returns 401 (e.g. return a failure result from transaction and map to error outside; do not throw a rollback-causing exception before commit). Do not revoke other login families. Expired/unknown token fails without revealing existence. Retain consumed digests as described above.
- Two simultaneous refreshes use strict reuse detection: at most one replacement succeeds, replay invalidates that family including the successor. Client must single-flight refresh; a lost response may require login again. Document tradeoff rather than weakening replay detection silently.
- Logout is idempotent, clears cookie even for unknown/expired token, revokes known family, and does not require an unexpired access JWT. Previously issued access JWTs can remain valid until expiration; no immediate global revocation claim. Disable/role changes likewise propagate through token expiry unless a future explicit revocation mechanism is implemented.

## 6. Detailed tasks and acceptance criteria

### BE-015 — Design User Database Schema [AI]
Dependencies: Phase 01. Implement the five tables, constraints, indexes and USER/ADMIN reference seed from section 3 via ordered Liquibase changesets. Verify fresh migration and re-run, runtime DML, migration metadata isolation and unique constraints. Deliver schema diagram or description and migration commands. Acceptance: clean migration against PostgreSQL, repeat no-op, FK/unique constraints enforced, no unrelated tables or destructive changes.

### BE-016 — Entity, Repository, DTO, Mapper [AI]
Dependencies: BE-015. Implement JPA entities with lazy relationships as appropriate, repository methods for canonical lookup, typed request/response DTOs, validation and explicit mapping. Do not use automatic mapping that exposes sensitive fields. Use optimistic versioning for profile changes; map conflicts to 409. Repository integration tests use real PostgreSQL. Acceptance: persistence and DTO serialization pass; no raw hash fields in public JSON; no cross-service repository access.

### BE-017 — Registration API [AI]
Dependencies: BE-015,016,019; public routing gated by BE-020–025. Implement canonical validation, atomic creation with USER role and default rating, conflict handling for duplicate concurrent registrations. Registration never accepts roles/rating/status and never auto-logs in. Acceptance: valid 201, invalid 400, duplicate 409 including concurrent canonical variants, DB password hash matches BCrypt, no user row without role after failed transaction. In DEFAULT mode test domain operations and controller with security-gated fixture; do not expose live routes prematurely.

### BE-018 — User Profile CRUD [AI]
Dependencies: BE-016; live protected endpoints require BE-020–025. Implement read self, patch self, and read public-facing profile; no delete/create admin API. Use authenticated UUID from trusted principal, not request body. Acceptance: own profile read/update, validation and missing user tests, private field exclusion for other user, immutable fields rejected, unauthorized access tests completed after security phase.

### BE-019 — BCrypt Password Hashing [AI]
Dependencies: BE-001 baseline, BE-016 integration. Implement `PasswordEncoder` bean and password policy in section 5. Acceptance: same password yields different salted hashes, valid matches, invalid fails, over-72-byte input rejected, password not logged/serialized. Test raw input only with synthetic credentials. Never use noop encoder in deployed profiles.

### BE-020 — Spring Security Configuration [SELF]
Dependencies: BE-019, Phase 01. Configure stateless MVC security, Resource Server decoder and safe exception handlers; method security where needed. Default deny unlisted endpoints. Permit only explicit public auth routes; refresh/logout apply cookie/CSRF checks; local diagnostics/docs/management only per Phase 01 profiles/network. Enforce section 5 origin and CORS policy; do not permit all `/api/**`. Acceptance: anonymous private request 401, forbidden authority 403, correct error envelope and no security bypass, CORS/preflight and cookie origin tests pass. No servlet session for bearer auth.

### BE-021 — Login API & JWT Generation [SELF]
Dependencies: BE-019,020, refresh family creation contract from BE-023. Implement credential lookup/dummy comparison, account status check, rate limits, RSA key loader, JWT issuer, secure initial session issuance. Coordinate BE-023 before completing login end-to-end. Acceptance: valid credentials yield signed JWT + cookie after persisted family, wrong/unknown/disabled credentials generic 401, correct claims/expiry and no secret logging, malformed key fails startup safely.

### BE-022 — JWT Validation across Microservices [SELF]
Dependencies: BE-020,021. Configure reactive Gateway JWT validation and MVC resource servers for User, Problem, Submission, Battle and Recommendation. Evaluation has no public API and retains restricted management endpoints; do not expose it via gateway. Keep future product endpoints disabled until implemented. Use explicit issuer/audience/algorithm/role checks and validate direct service access (Gateway not a trust boundary). Strip untrusted identity headers and keep bearer forwarding as required. Internal machine authentication is deferred; internal routes remain deny-by-default. Acceptance: valid JWT works on secured test endpoint at Gateway and direct service, wrong issuer/audience/signature/expired/missing sub/invalid roles rejected, no private key in validator modules, route ownership tests pass. No fake production business endpoints.

### BE-023 — Refresh Token Rotation [SELF]
Dependencies: BE-015,020,021 (co-develop issuance interface). Implement family lock, rotation, replay commit, absolute expiry, cookie policy and `Clock`. Never store plaintext. Acceptance: one-time rotation changes token, old token invalid, replay revokes successor but not other families, two concurrent refreshes obey strict policy, expired/disabled sessions rejected, failed transaction has no partial replacement, raw token absent DB/logs/JSON. Test against PostgreSQL, not H2 for locking semantics.

### BE-024 — Logout & Token Revocation [SELF]
Dependencies: BE-023. Implement current-family revoke and matching cookie clear. Allow logout even after access token expiry; cookie origin policy remains enforced. Acceptance: 204 no body, repeated/unknown token logout safe, revoked token cannot refresh, concurrent logout/refresh leaves no active family if logout wins/commits after rotation; existing access token lifetime limitation explicitly documented.

### BE-025 — Role-Based Access Control [SELF]
Dependencies: BE-020–022. Default registration USER; ADMIN only via trusted explicitly authorized provisioning; validate token roles and apply method/route guards. Document authoring permission contract for Phase 03. No premature admin business endpoints; verify role checks through test-only secured controller/method. Acceptance: USER cannot access ADMIN fixture (403), ADMIN can, anonymous 401, role injection via body/header fails, no real default admin credentials. Existing role changes take effect at next token issuance unless separately revoked.

### BE-026 — User Rating Management [AI]
Dependencies: BE-015,016; live routes gated by BE-020–025. Initialize rating 1200 at registration; read profile rating and paginated history. Implement read repository and DTOs; no Elo computation, queue listener, direct rating update API or leaderboard yet. Preserve unique `(user_id,battle_id)` for future idempotent Phase 09 writes. Acceptance: new user has 1200, history empty, fixture history paginated stably, no user can modify rating via profile; no fake business rows seeded.

### BE-027 — Authentication Integration Tests [SELF]
Dependencies: BE-015–026. Add unit tests for validators/mapper/token/time logic, MockMvc and WebTestClient security tests, PostgreSQL Testcontainers integration tests, concurrent registration/refresh/logout tests, direct-service bypass tests, key isolation, CSRF/CORS, cookies and gateway route collision tests. Exercise login→profile→refresh→logout sequence through Gateway and direct negative requests. Use synthetic accounts and ephemeral keys, no credential leaks. Acceptance: all relevant default and integration builds pass; report exact commands, passed/failed/skipped counts, environment and remaining limitations; no fabricated output.

## 7. Configuration and dependency order

Reuse Phase 01 env contract. Proposed additions (adapt names without breaking existing scripts):

| Variable | Purpose |
|---|---|
| `AUTH_JWT_ISSUER`, `AUTH_JWT_AUDIENCE` | Stable trusted issuer and audience |
| `AUTH_JWT_PRIVATE_KEY_FILE` | User Service only; protected PEM path |
| `AUTH_JWT_PUBLIC_KEY_FILE`, `AUTH_JWT_KEY_ID` | Trusted verifier config |
| `AUTH_ACCESS_TTL_SECONDS` | Default 900 |
| `AUTH_REFRESH_TTL_SECONDS` | Default 604800 absolute |
| `AUTH_CLOCK_SKEW_SECONDS` | Default 30 |
| `AUTH_BCRYPT_COST` | Default 12 |
| `AUTH_COOKIE_SECURE` | True outside explicit local HTTP |
| `AUTH_ALLOWED_ORIGINS` | Exact configured frontend origins |
| `AUTH_RATE_LIMIT_*` | Bounded local throttling settings |

Validate config at startup; never print keys, tokens or secrets; `.env.example` placeholders only. Document host-run env loading from Phase 01. No Redis/RabbitMQ dependency needed for User authentication in this phase. Recommended FULL_AI sequence: 015 → 016 → 019 → 017/018/026 domain work → 020 → 021/023 together → 022 → 024 → 025 → enable secured routes → 027. DEFAULT completes AI work then stops at security gates, with honest pending criteria. Gateway route enablement is conditional on security acceptance, not a calendar milestone.

## 8. Definition of done and verification

Use actual Phase 01 wrapper/profile names; examples below assume documented layout:

```bash
./scripts/dev-up.sh
cd backend
./mvnw -B -ntp clean verify
./mvnw -B -ntp -pl user-service,api-gateway -am verify -Pintegration
```

Run integration tests for all changed validator services too, and perform a local Gateway smoke test using actual start commands and cookie jar with restrictive permissions. Never echo bearer/refresh tokens in reports. Delete temporary cookie/key files after tests; do not delete persistent volumes. Validate Liquibase runtime/migrator separation, health endpoints and generated OpenAPI. Confirm no secret files staged, no broad route regression, no other phase business logic added. Do not mark tests passing if Docker or required dependencies unavailable; report blocked commands and exact errors. Default mode is not a completed authentication phase until SELF tasks pass.

Deliver `docs/phase-02/API_CONTRACT.md`, `SECURITY_DESIGN.md`, `TASK_CHECKLIST.md` and `IMPLEMENTATION_REPORT.md`, including actual rename mapping, task status (PASS/PARTIAL/BLOCKED/NOT STARTED), files changed, exact commands/results, decisions and limitations. Update main README with MeetCode branding and local setup instructions. Document required React changes (Bearer header, credentialed cookie refresh, single-flight rotation, no refresh storage in JS); do not rewrite frontend in this phase. Phase 03 may consume JWT role contracts only after verified security gate.

## 9. Agent task checklist

- [ ] BE-015 — User schema [AI]
- [ ] BE-016 — Entities/repositories/DTOs/mappers [AI]
- [ ] BE-017 — Registration [AI]
- [ ] BE-018 — Profile CRUD [AI]
- [ ] BE-019 — BCrypt [AI]
- [ ] BE-020 — Spring Security [SELF]
- [ ] BE-021 — Login & JWT [SELF]
- [ ] BE-022 — Cross-service JWT validation [SELF]
- [ ] BE-023 — Refresh rotation [SELF]
- [ ] BE-024 — Logout/revocation [SELF]
- [ ] BE-025 — RBAC [SELF]
- [ ] BE-026 — Rating read model [AI]
- [ ] BE-027 — Auth integration tests [SELF]

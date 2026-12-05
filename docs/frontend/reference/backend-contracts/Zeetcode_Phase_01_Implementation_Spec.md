# Zeetcode — Phase 01: Project Initialization

**Document type:** Implementation specification for AI coding agents  
**Milestone:** M1 — Basic Backend  
**Scope:** BE-001 through BE-014 (14 tasks)  
**Owner:** AI for all tasks  
**Prerequisites:** None  
**Status:** Planned; no implementation or test results are claimed by this document.

## 1. Objective and execution policy

Build a reproducible Java backend foundation for Zeetcode, a competitive programming platform with asynchronous code evaluation, real-time 1v1 battles and personalized AI problem recommendations.

At the end of Phase 01, all application skeletons must compile, start independently and expose health endpoints. Local infrastructure must start with one Docker Compose command. Gateway routing, storage ownership, migration setup, error contracts and local documentation must be tested. No product business logic is required yet.

This expands `docs/PHASE_01.md` from the previous Zeetcode backend docs, retaining its 14 task IDs and service ownership from `docs/ARCHITECTURE.md`. The user's instruction authorizes the agent to implement **all 14 tasks in one run**, including code, configuration, tests, documentation and fixes. This overrides the earlier one-task-at-a-time restriction only for Phase 01. Execute in dependency order; do not stop after each task to ask for approval. Continue with unrelated tasks if a genuine blocker arises, but report blocked tasks rather than inventing success. Do not start Phase 02 or any later business feature.

### Repository safety

Inspect the existing repository, working tree, API contract, frontend routes, Docker configuration and ports first. Record the current state and conflicts in `docs/phase-01/IMPLEMENTATION_REPORT.md`. This specification targets a Java rebuild; the existing Node.js repository was not audited file by file when drafting it. Preserve existing Node.js services, frontend and API contracts. If `be/` already contains the legacy code, use `backend/` for the new Java reactor. If the Java reactor already exists elsewhere, reuse it and document the mapping. Never overwrite unrelated changes, delete legacy services, reset Git history, or run destructive database/volume commands without explicit permission. Do not push or deploy without authorization.

### Non-goals

- Registration, login, JWT issuance, refresh-token rotation and user CRUD: Phase 02.
- Problem CRUD, tag management and real test-case APIs: Phase 03.
- Submission jobs, outbox, judge execution, sandbox images and consumers: Phases 04–06.
- Matchmaking, WebSocket/STOMP sessions, battle state, Elo and leaderboard: Phases 07–09.
- Actual AI integration, skill scoring, recommendation processing and provider keys: Phase 13.
- Kubernetes, Kafka, Eureka, Config Server, public cloud deployment, frontend rewrite and production performance claims.

## 2. Technology decisions

| Area | Required choice |
|---|---|
| Language | Java 21 LTS |
| Framework | Spring Boot, compatible Spring Cloud release train |
| Build | Maven multi-module, Maven Wrapper, Maven Enforcer |
| REST | Spring MVC for business services |
| Gateway | Spring Cloud Gateway Server WebFlux (reactive only) |
| Persistence | Spring Data JPA + PostgreSQL for relational owners; Spring Data MongoDB for Problem |
| Migrations | Liquibase for PostgreSQL; later versioned MongoDB index/data migrations |
| Cache | Spring Data Redis |
| Messaging | RabbitMQ + Spring AMQP |
| Object storage | MinIO, S3-compatible; AWS SDK for Java v2 or MinIO Java SDK, choose one |
| API docs | springdoc-openapi, matching Boot major version |
| Tests | JUnit Jupiter, Mockito, Spring Boot Test, Testcontainers |
| Health | Spring Boot Actuator, custom health indicators when necessary |
| Runtime | Docker Compose v2 for local infrastructure; optional local application container profile |

Version policy: Java 21 is fixed. Prefer a currently supported stable Spring Boot release and its officially compatible Spring Cloud BOM, plus the matching springdoc major. For example Boot 4.0.x / Cloud 2025.1.x / springdoc 3.x is a compatible family, subject to actual support and dependency resolution at implementation time. If choosing a different family, document why. Do not disable Spring Cloud compatibility verification. Pin exact released Maven versions and container tags (prefer digest pins for reproducibility); do not use `LATEST`, `SNAPSHOT`, floating `latest` image tags or unverified release candidates. Prefer Boot-managed versions where available. Record all selected versions and links in `docs/phase-01/VERSIONS.md`. Verify dependency resolution and build before marking BE-001 done. Do not select a framework version solely from an old source POM.

Reference compatibility sources (verify current support before implementation):
- https://spring.io/projects/spring-cloud/
- https://spring.io/blog/2026/01/29/spring-cloud-2025-1-1-has-been-released/ (use official Spring Cloud release notes if this URL has moved)
- https://springdoc.org/

## 3. Target layout

```text
zeetcode/
  backend/
    pom.xml
    mvnw
    mvnw.cmd
    .mvn/wrapper/
    common/
    api-gateway/
    user-service/
    problem-service/
    submission-service/
    evaluation-service/
    battle-service/
    recommendation-service/
  infrastructure/
    docker-compose.yml
    postgres/init/
    mongo/init/
    rabbitmq/
    minio/init/
  scripts/
    init-local-env.sh
    dev-up.sh
    dev-down.sh
    phase01-smoke.sh
  docs/
    ARCHITECTURE.md
    PHASE_01.md
    phase-01/
      LOCAL_SETUP.md
      API_CONVENTIONS.md
      VERSIONS.md
      IMPLEMENTATION_REPORT.md
  .env.example
  .gitignore
  README.md
```

Each executable service has its own `pom.xml`, application entry point, `src/main/resources/application.yml`, local and test configuration, and `src/test/java`. Use base package `com.zeetcode.<service>` (e.g. `com.zeetcode.submission`); reuse an established Java group/package name if present. Maven group `com.zeetcode`, artifact `zeetcode-backend`, version `0.1.0-SNAPSHOT` for the local project itself (no SNAPSHOT external dependencies). Organize code by responsibility: `config`, `controller`, `service`, `repository`, `domain`, `dto`, `exception`, `integration` only where needed. Do not create empty layers solely for appearance.

`common` is a plain Java library for technical utilities and shared wire contracts: response DTOs, page metadata, error codes and correlation ID conventions. Keep domain entities, JPA repositories, service logic, credentials and application startup classes out of it. MVC and reactive adapters remain in their own applications or separate narrowly scoped libraries; no servlet dependency may leak into Gateway.

### 3.1 Service ownership and default host ports

| Application | Port | Storage / infrastructure dependencies in Phase 01 |
|---|---:|---|
| api-gateway | 8080 | None required; routes are configurable |
| user-service | 8081 | PostgreSQL `zeetcode_user` |
| problem-service | 8082 | MongoDB `zeetcode_problem`, MinIO, Redis |
| submission-service | 8083 | PostgreSQL `zeetcode_submission`, RabbitMQ |
| evaluation-service | 8084 | RabbitMQ; no persistent DB or Docker socket yet |
| battle-service | 8085 | PostgreSQL `zeetcode_battle`, Redis, RabbitMQ |
| recommendation-service | 8086 | PostgreSQL `zeetcode_recommendation`, Redis, RabbitMQ; no LLM call |

The existing roadmap originally initializes five business services. This spec adds the Recommendation Service as a sixth empty skeleton and a dedicated database under the same BE-002/005/010 tasks, to avoid restructuring when Phase 13 starts. It does not move any Phase 13 business functionality forward. One local PostgreSQL instance may host separate databases; no shared business tables or cross-service joins.

### 3.2 Local infrastructure ports (override using environment variables)

| Dependency | Host ports (default) | Container address on Compose network |
|---|---|---|
| PostgreSQL | 5432 | postgres:5432 |
| MongoDB | 27017 | mongodb:27017 |
| Redis | 6379 | redis:6379 |
| RabbitMQ | 5672, 15672 | rabbitmq:5672 (management 15672) |
| MinIO | 9000, 9001 | minio:9000 (console 9001) |

Bind published infrastructure ports to `127.0.0.1` by default. Run Java apps on the host in the primary local workflow; optional container mode must use Compose service names rather than `localhost`. Ports may conflict with existing Node.js or local databases; use configurable overrides, report actual ports, never kill another process. A gateway port override is allowed. No public infrastructure exposure.

## 4. Detailed tasks

### BE-001 — Initialize Maven multi-module project [AI]

**Dependencies:** None.

Implement the parent POM, Maven Wrapper for Unix/Windows, compatible Boot parent/dependency management and Cloud BOM, compiler release 21, Enforcer checks for JDK/Maven, plugin management for compiler/Surefire/Failsafe and dependency version pinning. Include all eight child modules (six business services, Gateway and common). Apply Boot repackage only to executable services; common must remain a normal JAR. Configure unit tests as `*Test` and integration tests as `*IT`, with explicit Docker-dependent integration profile (`integration`) and a documented distinction between the two. Use stable released tooling, preserve wrapper executable permission, and avoid putting every starter into the parent dependencies.

**Deliverables:** Parent/child POMs, wrapper, version register, build instructions.

**Acceptance criteria:** `cd backend && ./mvnw -B -ntp clean verify` succeeds after dependent modules are implemented; all modules resolve; Java 21 enforced; no circular module dependencies; `common` is not an executable application; default build does not require live infrastructure. Docker integration tests are separately executed in the final gate.

### BE-002 — Initialize five Spring Boot services + Recommendation skeleton [AI]

**Dependencies:** BE-001.

Create entry points for User, Problem, Submission, Evaluation, Battle and Recommendation; no domain entities or sample business records. Use service-specific starters only: MVC/validation/Actuator for business apps, JPA only for relational owners, MongoDB only for Problem, Redis/AMQP only for listed dependencies. Evaluation is a worker-capable application with a small HTTP management surface; no public product API. Recommendation is an empty service, not an AI client. Each service has unique `spring.application.name`, configurable port, profile files and one local-only diagnostic `GET /api/v1/system/<service-key>/ping` for route testing (e.g. `user`, `problem`, `submission`, `battle`, `recommendation`). Evaluation exposes its health directly but is never publicly routed. Return the standard envelope once BE-012 is implemented. Restrict diagnostics to local/test profiles; no fake user records, authentication or judgment results. Add context tests with explicit mocked infrastructure or isolated test config, plus integration context tests using Testcontainers/Compose once infra exists.

**Acceptance criteria:** Each service packages and starts independently against intended infra; health responds on its configured port; tests verify distinct application names and local ping endpoints; diagnostics disabled outside local/test; no service depends on another service's executable JAR.

### BE-003 — Setup API Gateway [AI]

**Dependencies:** BE-001, BE-002.

Use Spring Cloud Gateway WebFlux and static environment-configurable upstream URIs. Keep original paths; do not strip `/api/v1` unless an existing documented contract requires it. Define explicit routes with path/method constraints as appropriate and ensure specific paths win before broad user patterns. No Eureka, load balancer or JWT implementation yet. In Phase 01 only local diagnostic routes are enabled; reserve the following production route ownership in documentation/config for future phases, with public business routes off until authorization exists. Never expose internal endpoints, management endpoints or Swagger through a catch-all route. Gateway itself has its own Actuator. Set connect/response timeouts (initial proposal 2s/5s, configurable), local CORS allowlist (default `http://localhost:5173`), and consistent correlation ID propagation. Reject/replace invalid incoming IDs (e.g. UUID format) and ensure response ID matches. Do not forward arbitrary user-controlled identity headers as trusted identity. Handle reactive errors without MVC advice.

| Future path | Owner |
|---|---|
| `/api/v1/auth/**`, `/api/v1/users/me`, `/api/v1/users/{id}`, `/api/v1/users/{id}/rating-history`, `/api/v1/leaderboard` | User |
| `/api/v1/problems`, `/api/v1/problems/{id}`, `/api/v1/problems/{id}/examples`, `/api/v1/problems/{id}/test-cases` | Problem |
| `/api/v1/submissions/**`, `/api/v1/users/me/submissions`, `/api/v1/problems/{id}/submissions` | Submission |
| `/api/v1/battles/**`, `/api/v1/matchmaking/**`, `/api/v1/users/me/battles` | Battle |
| `/api/v1/users/me/skills`, `/api/v1/users/me/recommendations/**` (including collection root) | Recommendation |
| `/internal/**`, `/actuator/**` of downstream apps | Never publicly routed |

Use exact/segment-aware patterns. Test `/users/me/submissions` vs User, `/problems/{id}/submissions` vs Problem, and AI routes vs User with test upstreams; verify unknown route 404, inaccessible internal/actuator paths, allowed/disallowed CORS, backend timeout and correlation propagation. Do not log authorization or payloads.

**Acceptance criteria:** Gateway local ping reaches the correct service; routing tests cover collisions and deny internal paths; upstream URIs configurable; no Spring MVC starter on Gateway; no claims that Phase 01 is a secured public deployment.

### BE-004 — Setup Docker Compose infrastructure [AI]

**Dependencies:** BE-001; coordinate with BE-005–009.

Create `infrastructure/docker-compose.yml` for PostgreSQL, MongoDB, Redis, RabbitMQ management and MinIO, plus idempotent one-shot provisioning where required. Pin images, use named volumes, one private Compose network, loopback port bindings, health checks with bounded start period/retries and appropriate restart policies. Do not embed secrets in YAML. Use `.env.example` with variable names and placeholders; `scripts/init-local-env.sh` generates strong random local passwords, never overwrites an existing `.env`, and applies restrictive permissions where supported. Use explicit root/project path resolution in scripts so invocation works from any directory; pass `--env-file` consistently. Add `dev-up.sh` and `dev-down.sh` (non-destructive; no volume removal). Local setup must work with Docker Desktop on macOS including Apple Silicon where supported; document any architecture/image limitations instead of silently forcing amd64. Check container health and one-shot exit status; a running container alone is not success. Keep apps host-run by default to avoid 7 JVMs in containers during development; optional app profile is not required.

**Acceptance criteria:** `docker compose --env-file .env -f infrastructure/docker-compose.yml config --quiet` passes; `./scripts/dev-up.sh` starts all five dependency types and successful provisioning; restart retains data; `dev-down.sh` preserves volumes. Missing required config fails clearly without printing passwords. No privileged containers, host networking or Docker socket mounts in Phase 01.

### BE-005 — Configure PostgreSQL [AI]

**Dependencies:** BE-004.

Create `zeetcode_user`, `zeetcode_submission`, `zeetcode_battle`, `zeetcode_recommendation`. For each database create distinct migration and runtime credentials/roles; use bootstrap admin only during provisioning. Migration role owns its schema/DDL, runtime has CONNECT/USAGE and only necessary DML/sequence permissions, not CREATE/DROP/ALTER schema/table privileges. Revoke default PUBLIC connect on owned databases where appropriate and PUBLIC CREATE on schemas; grant only each service's role pair access to its own DB. Configure default privileges for future business tables/sequences from the actual creator role, while explicitly excluding Liquibase tracking tables from runtime access. Store migrations in a restricted metadata schema if convenient. Runtime uses `spring.datasource.*`; Liquibase uses separately configured migration credentials only in local migration mode or explicit migration job. Set Hibernate `ddl-auto=validate`, UTC timezone, bounded Hikari pool (e.g. max 5 per service locally), and sensible timeouts. No product tables until their owning phases.

Implement safe provisioning: use validated fixed database/role identifiers, quote values correctly and never print passwords. PostgreSQL initial entrypoint scripts only run on a fresh volume; supply an idempotent provisioning/check command for existing volumes and document password rotation. Do not automatically drop DBs or silently reset roles.

**Acceptance criteria:** All four owners connect to their own database; negative tests verify runtime cannot create tables or access another service database and cannot modify migration metadata; migration role can apply its own migrations. Re-run provisioning safely without data loss. No superuser credential used by app.

### BE-006 — Configure MongoDB [AI]

**Dependencies:** BE-004.

Provision `zeetcode_problem` and a restricted application user authenticated against the intended database; bootstrap root only for provisioning. Grant `readWrite` on the single problem DB or narrower privileges if justified. Configure URI via env and correctly encode credentials; do not log connection string. Enable MongoDB health check with actual authentication. Define a versioned directory/convention for later collection/index migrations; no business collections or seed problems now. Make init/re-provision process idempotent and document persisted volume behavior.

**Acceptance criteria:** Integration test writes/reads/deletes a synthetic record in a temporary collection; credentials cannot write to an unrelated database; application health is UP when MongoDB accessible and DOWN when unavailable. Clean up smoke test data.

### BE-007 — Configure Redis [AI]

**Dependencies:** BE-004.

Configure password-protected local Redis (or ACL users if using distinct service credentials). Use Spring Data Redis in Problem, Battle and Recommendation; choose explicit string/JSON serializers and namespaced keys `zeetcode:<service>:...`; never Java native deserialization for untrusted data. Configure command/connect timeouts and local persistence setting; do not rely on Redis as durable business authority. A shared local instance with key namespaces is not an authorization boundary; record this limitation and consider per-service ACLs for later deployment. Do not flush the database. No matchmaking/cache business logic now.

**Acceptance criteria:** Integration tests perform set/get with a short TTL and await expiry, validate auth failure for incorrect credentials, clean only test-specific keys, and verify readiness when Redis unreachable.

### BE-008 — Configure RabbitMQ [AI]

**Dependencies:** BE-004.

Provision broker with management UI, dedicated vhost `/zeetcode`, non-default local application credentials scoped to vhost, and separate management/admin credentials. Do not use guest in applications. Configure connection timeout and automatic recovery compatible with Spring AMQP, leave actual queue topology and message handling for Phase 04/06. Provision idempotently (definitions or bootstrap script), avoid passwords in committed definitions. Integration tests may declare ephemeral or unique test exchange/queue, publish one synthetic message, consume/ack and remove resources; do not create production job consumers yet. If per-service broker credentials are deferred, document this as local-only limitation and ensure permissions never extend to unrelated vhosts.

**Acceptance criteria:** Authenticated AMQP connection succeeds for listed owners, wrong vhost/credentials rejected, smoke publish/consume passes, broker health reflects connectivity, no business messages or queue topology activated in Phase 01.

### BE-009 — Configure MinIO Object Storage [AI]

**Dependencies:** BE-004.

Run MinIO server and a pinned client or SDK bootstrap job. Create private bucket `zeetcode-testcases`, with public/anonymous access disabled. Create restricted Problem Service credential limited to required bucket/object permissions (list bucket and read/write objects within the intended prefix; delete only if explicitly needed for test cleanup/maintenance). Root credentials stay in bootstrap; Evaluation does not receive MinIO credentials yet and will retrieve authorized evaluation data via Problem in later phases. Configure endpoint, region, credentials and path-style access where required. Add a small object-storage adapter with bounded timeouts and no business upload endpoint. Health indicator uses a permitted read-only check (bucket existence/list or equivalent), not object writes. Avoid logging object contents or presigned URLs.

**Acceptance criteria:** Scoped credential uploads/downloads a unique synthetic object, cleanup works with appropriate test privilege, anonymous object access denied, unrelated bucket/admin operation denied, repeated bootstrap safe. Test does not expose real hidden test cases.

### BE-010 — Setup Liquibase database migrations [AI]

**Dependencies:** BE-005.

Create separate `src/main/resources/db/changelog/db.changelog-master.yaml` per relational owner, plus ordered child changelogs as needed. Baseline should initialize migration metadata and verify intended schema without creating speculative user/problem/submission/battle/recommendation domain tables. Use valid Liquibase format and stable change IDs; do not edit applied changesets. Explicitly wire dedicated migration credentials, restrict changelog tracking tables, and set `spring.jpa.hibernate.ddl-auto=validate`. For local dev, allow Liquibase startup using migration-only credentials; for future deployment disable runtime migrations and document explicit migration job/profile. Do not run migrations against other services' DBs; do not use `create-drop` as a substitute. If using a small baseline verification changeset, document it and avoid unneeded placeholder tables.

**Acceptance criteria:** Each owner's changelog validates/applies on fresh DB; repeat startup/update leaves no pending changes or checksum errors; runtime can start with only runtime privileges when migrations are disabled; tests verify migration metadata isolation. Document exact migration and inspect commands (or Maven/runner equivalents actually implemented).

### BE-011 — Global exception handling [AI]

**Dependencies:** BE-002, coordinate BE-012.

Define common error DTOs and stable `error.code` values. Implement MVC `@RestControllerAdvice` for business services and reactive error handling for Gateway. Map validation/bad JSON/invalid type to 400, unauthenticated to 401 when authentication exists, forbidden to 403, missing resource to 404, conflict to 409, rate limit to 429 when enabled, unexpected errors to 500, upstream unavailable/timeout to 502/503/504 as appropriate. Handle framework-generated errors consistently where feasible; do not claim full future security behavior is implemented. Include request ID, safe timestamp and optional field errors. Do not return raw exceptions, SQL details, secrets, source code or stack traces. Log server errors with request ID using safe structured fields, without leaking request bodies. Add test-only endpoints or test controllers for negative cases, not production error generators.

**Acceptance criteria:** MockMvc/WebTestClient tests cover malformed JSON, validation, not-found, conflict, unexpected failure, gateway upstream failure and correlation ID; correct HTTP status and stable error envelope; no stack traces or sensitive strings in responses.

### BE-012 — Standard API response and pagination [AI]

**Dependencies:** BE-001, BE-011 (co-develop shared DTOs before adapters).

Define immutable Java records or equivalent typed classes for `ApiResponse<T>`, `ApiError`, `FieldError`, `PageResponse<T>`, `PageMetadata`. Use ISO-8601 UTC timestamps, UUID request ID and stable field names. Never serialize JPA entities directly. For REST lists use zero-based `page=0`, `size=20`, maximum size 100, `size >= 1`, `page >= 0`; invalid bounds return 400, no silent clipping. Sort fields must be allowlisted by future domain APIs and have stable unique tie-breaker. Avoid `200 OK` for errors, and do not wrap `204 No Content`, Actuator or OpenAPI responses. Future `202 Accepted` is a successful async response, not completed judgment. Preserve legacy frontend API contract where required; if incompatible, document adapter/versioning instead of changing frontend in this phase.

Success example (`GET /api/v1/system/user/ping`, local only):

```json
{
  "success": true,
  "data": {"service": "user-service", "status": "UP"},
  "requestId": "f113c500-16bc-48c1-99c5-31d14b3901d2",
  "timestamp": "2026-12-05T00:00:00Z"
}
```

Error example (`HTTP 400`):

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Request validation failed",
    "details": [{"field": "size", "message": "must be between 1 and 100"}]
  },
  "requestId": "f113c500-16bc-48c1-99c5-31d14b3901d2",
  "timestamp": "2026-12-05T00:00:00Z"
}
```

Paginated success `data` example:

```json
{"items": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0, "hasNext": false, "hasPrevious": false}
```

Use deterministic JSON inclusion rules for optional fields, documented in `API_CONVENTIONS.md`. Add DTO serialization and pagination tests. Cursor pagination is deferred to Phase 11.

**Acceptance criteria:** Every local diagnostic API follows documented envelope; errors match BE-011; pagination handles empty, first, last and invalid pages; framework endpoints retain native format. Shared common module remains domain-independent.

### BE-013 — Setup Swagger/OpenAPI [AI]

**Dependencies:** BE-002, BE-012.

Configure compatible springdoc starter for MVC REST services, with separate title/version per service and local `/v3/api-docs` and `/swagger-ui/index.html`. Document only implemented endpoints and real schemas, including error responses and pagination contracts. Describe future Bearer JWT scheme without implying current diagnostics require or implement JWT. Exclude internal and health endpoints from public OpenAPI. Evaluation has no product REST contract; document it as worker/management-only rather than creating fake endpoints. Gateway does not need to aggregate Swagger in Phase 01. Disable docs UI and API docs outside local/test unless explicitly enabled in a protected deployment. Do not expose hidden test cases, secrets, admin tokens or sample real personal data.

**Acceptance criteria:** Local OpenAPI JSON and UI are accessible for User, Problem, Submission, Battle and Recommendation; spec contains actual diagnostics and correct response schemas; validate generated JSON; production profile has docs disabled by default. No frontend changes.

### BE-014 — Health checks and environment variables [AI]

**Dependencies:** BE-002–013.

Use Actuator health groups `/actuator/health/liveness` and `/actuator/health/readiness`, enable probes even outside Kubernetes, and keep sensitive health details hidden. Liveness reflects application process health, not external databases; readiness includes each service's required dependencies from section 3.1 (JPA/DB, MongoDB, Redis, RabbitMQ, MinIO custom check), plus readiness state. Gateway readiness reflects its own ability to accept routes, not every downstream service, to avoid global failure when one service is down. Verify custom indicators are time-bounded and use minimal permissions. Expose only necessary health endpoints locally; no env/configprops/heapdump/loggers endpoints publicly; no management endpoint proxy via gateway.

Use configuration properties validation where appropriate, explicit local/test/production profiles, mandatory non-local secrets and defaults only for non-sensitive local values. Fail clearly when required settings absent. Use a local env generator and documented loading approach: host-run Maven does not read Compose `.env` automatically, so source generated shell-compatible env through a wrapper (or use a tested dotenv import); do not assume hidden magic. Avoid committing `.env`, credential files, build outputs, IDE state or tokens. Add safe logs and request IDs, no real payload logging. Ensure DB, Redis and AMQP connections have bounded timeouts. Application startup may fail when mandatory dependencies are absent; readiness checks after startup must still detect outages.

**Acceptance criteria:** All apps start with intended config; liveness UP and readiness UP with healthy dependencies; stop or isolate a required dependency in a controlled test and verify affected readiness DOWN while liveness remains UP (when process remains running); recover dependency and verify readiness UP. Required env validation, restricted actuator exposure, and secret scan pass. Document exact steps and report actual output.

## 5. Environment variable contract

Use consistent names; add documented overrides as needed. `.env.example` contains names and non-secret defaults only. `init-local-env.sh` generates usable secret values. The actual `.env` stays untracked. Do not source arbitrary untrusted files or interpolate unchecked shell input. The host-run wrapper may load only the locally generated, shell-compatible configuration. Prefer separate least-privilege app and migration credentials; do not pass bootstrap secrets to individual app processes unnecessarily.

| Variable / pattern | Purpose |
|---|---|
| `GATEWAY_PORT`, `USER_PORT`, `PROBLEM_PORT`, `SUBMISSION_PORT`, `EVALUATION_PORT`, `BATTLE_PORT`, `RECOMMENDATION_PORT` | Host app ports (section 3.1 defaults) |
| `USER_SERVICE_URL`, `PROBLEM_SERVICE_URL`, `SUBMISSION_SERVICE_URL`, `BATTLE_SERVICE_URL`, `RECOMMENDATION_SERVICE_URL` | Gateway upstream URLs |
| `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_ADMIN_USER`, `POSTGRES_ADMIN_PASSWORD` | PostgreSQL host/bootstrap |
| `<OWNER>_DB_NAME`, `<OWNER>_DB_USER`, `<OWNER>_DB_PASSWORD`, `<OWNER>_DB_MIGRATOR_USER`, `<OWNER>_DB_MIGRATOR_PASSWORD` | Owner-specific DB credentials; OWNER = USER, SUBMISSION, BATTLE, RECOMMENDATION |
| `MONGO_HOST`, `MONGO_PORT`, `MONGO_ADMIN_USER`, `MONGO_ADMIN_PASSWORD`, `PROBLEM_MONGO_DB`, `PROBLEM_MONGO_USER`, `PROBLEM_MONGO_PASSWORD` | MongoDB bootstrap and app access |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Redis local connection |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_MANAGEMENT_PORT`, `RABBITMQ_VHOST`, `RABBITMQ_ADMIN_USER`, `RABBITMQ_ADMIN_PASSWORD`, `RABBITMQ_APP_USER`, `RABBITMQ_APP_PASSWORD` | Broker configuration |
| `MINIO_ENDPOINT`, `MINIO_PORT`, `MINIO_CONSOLE_PORT`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `PROBLEM_S3_ACCESS_KEY`, `PROBLEM_S3_SECRET_KEY`, `PROBLEM_S3_BUCKET` | Object storage and scoped Problem credentials |
| `CORS_ALLOWED_ORIGINS`, `SPRING_PROFILES_ACTIVE` | Local profile and frontend origins |

JWT secrets and AI provider credentials are intentionally absent in this phase. Never reuse production credentials in local development.

## 6. Execution sequence and verification

Implement in the following dependency order (task IDs remain unchanged):

1. BE-001: build structure and dependency selection.
2. BE-002 and BE-003: service skeletons and route configuration.
3. BE-004 through BE-010: infrastructure, provisioning, data ownership, migrations.
4. BE-012 then BE-011: shared wire contracts, adapters and exception mapping; integrate diagnostic endpoints.
5. BE-013 and BE-014: API documentation, health, environment and final verification.

Iterate where dependencies require it. Temporary stubs are allowed only during implementation; final checks must use real local infrastructure or isolated Testcontainers for integration tests. Do not silently skip tests or change assertions just to achieve green builds.

### Expected developer commands

From repository root (agent must create these scripts or document equivalent exact commands):

```bash
java -version
docker compose version
./scripts/init-local-env.sh
./scripts/dev-up.sh
(cd backend && ./mvnw -B -ntp clean verify)
(cd backend && ./mvnw -B -ntp -Pintegration verify)
```

Create `scripts/run-service.sh <module>` to load only required local configuration and run the packaged JAR or Maven service with its dependencies correctly resolved. Document both macOS/Linux and Windows Maven wrapper equivalents; shell scripts may target macOS/Linux, with manual Windows alternatives. For example after successful packaging, start in separate terminals:

```bash
./scripts/run-service.sh user-service
./scripts/run-service.sh problem-service
./scripts/run-service.sh submission-service
./scripts/run-service.sh evaluation-service
./scripts/run-service.sh battle-service
./scripts/run-service.sh recommendation-service
./scripts/run-service.sh api-gateway
```

Run `./scripts/phase01-smoke.sh` to check all local health endpoints, five gateway ping paths, denial of internal routes, and API docs endpoints using actual configured ports. Script must exit nonzero on failure, use bounded waits, and not print secrets. Document diagnostic troubleshooting (`docker compose ... ps`, restricted logs, port conflicts, credential and volume behavior). Stop only project-owned processes; `./scripts/dev-down.sh` must not delete volumes. Do not run destructive outage testing against an existing user's data; use isolated Testcontainers or explicitly disposable local infrastructure.

### Final test matrix

| Test group | Required evidence |
|---|---|
| Build | Reactor clean verify; dependency tree and Java version |
| Unit tests | DTO, validation, error mapping and configuration tests |
| Routing | Each local ping; specific path precedence with mock upstreams; unknown/internal routes; CORS and upstream timeouts |
| PostgreSQL | Four DBs; runtime/migrator restrictions; migrations fresh and repeated |
| MongoDB | Authenticated CRUD and unrelated DB denied |
| Redis | Authenticated set/get/expiry and wrong credentials denied |
| RabbitMQ | Vhost/auth, synthetic publish/consume and cleanup |
| MinIO | Private bucket, scoped object I/O, denied anonymous/admin access |
| Service startup | Seven independently running applications (including gateway) |
| Health | Liveness/readiness and controlled dependency failure/recovery |
| API contract | Valid OpenAPI for five local REST services, correct envelope, docs disabled outside local/test |
| Configuration | Secret scan, env generation idempotence, no floating image tags, no committed credentials |

Docker unavailable, network dependency resolution errors or inaccessible ports are real blockers, not passing tests. Record each result PASS / FAIL / BLOCKED / NOT RUN with the actual command and relevant sanitized evidence. Only mark a task complete once its acceptance criteria pass.

## 7. Definition of done and handover

- All BE-001–BE-014 task acceptance criteria pass and the report lists every task separately.
- Repository builds using the documented Maven wrapper and Java 21.
- All required infra is provisioned and services connect with scoped credentials.
- Gateway routes and standardized responses work in local smoke tests.
- No product logic for Phase 02 onward, no publicly accessible unprotected business endpoints, no frontend edits, no legacy service deletion.
- `docs/phase-01/LOCAL_SETUP.md`, `VERSIONS.md`, `API_CONVENTIONS.md`, and `IMPLEMENTATION_REPORT.md` exist and reflect the actual code.
- Report includes initial repo state, architecture decisions, changed files, exact commands, test counts/results, unresolved issues, and next steps. Update `docs/PHASE_01.md` checklist only for verified tasks. Any mismatch with the old roadmap (such as the additional Recommendation skeleton) must be recorded.

Suggested local diagnostic response is not a product API. This phase is a development foundation, not a production-ready judge or a deployed AI system. No benchmarks are claimed.

## 8. Copy-ready instruction for the AI coding agent

> Act as a senior Java backend engineer. Read this entire specification and the existing Zeetcode architecture and repository before editing. Implement Phase 01 end-to-end, BE-001 through BE-014, including the Recommendation Service skeleton. Every task is assigned to you. Work through dependency order without pausing for individual task approval. Preserve existing source code and frontend, implement and test the actual infrastructure, pin compatible versions, and fix issues discovered by tests. Do not start Phase 02 or implement AI provider calls, matchmaking, judging, or business CRUD. Never invent secrets, tests, or performance results; generate only local credentials as specified. If a real environment blocker occurs, complete independent tasks and report the blocker. Finish with the implementation report and runnable setup instructions, marking only verified tasks complete. Do not deploy, push, delete volumes, or alter unrelated files.

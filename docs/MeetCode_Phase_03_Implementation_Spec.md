# MeetCode — Phase 03: Problem Service

**Execution mode:** FULL_AI — all 12 tasks are assigned to the coding agent.  
**Milestone:** M1 — Basic Backend  
**Task range:** BE-028–BE-039  
**Prerequisites:** Phase 01 infrastructure and Phase 02 security  
**Status:** Implementation specification; not implemented or tested by this document.

## 1. Objective and execution instructions

Implement the Problem Service for MeetCode, a Java competitive programming platform with asynchronous code judging, real-time 1v1 battles and personalized AI recommendations. Deliver a complete admin authoring workflow, published problem catalog, stable skill taxonomy, language templates, secure test-case storage, immutable problem versions, internal read contracts and Redis caching.

Complete all 12 tasks autonomously, including versioning and caching (previously SELF). Work in dependency order, not necessarily numeric order. Run tests and fix issues as you proceed. Do not ask for approval between tasks; report genuine blockers and complete independent work safely. Do not mark unverified tasks complete.

### Preflight

1. Inspect the actual repository, Maven reactor, Phase 01/02 reports, API conventions, existing Problem skeleton, gateway routes, security config, MinIO adapter and legacy frontend contracts. Record baseline build/test results. Reuse existing Java 21, Spring Boot, Spring Cloud and Maven versions; do not introduce a new version family or unrelated framework. If prerequisites are missing, do not bypass authentication or rewrite unrelated phases; report the gap.
2. Use **MeetCode** branding. Preserve existing Java packages, DB names, Docker volume identities, JWT issuer/audience, Redis prefix and bucket names where already deployed (including legacy `zeetcode_*` names). Never reset Git, delete volumes, change applied migrations, overwrite existing secrets or deploy. Preserve legacy Node.js code, frontend and unrelated working-tree changes.
3. Reuse `ApiResponse`, `PageResponse`, global exception handling, request IDs, configuration conventions and the Phase 02 RSA JWT validator. Add explicit Problem routes only when downstream authorization is implemented. Record frontend contract incompatibilities instead of silently changing frontend code.
4. This spec expands the original Phase 03 roadmap and aligns with the Phase 01, Phase 02 and AI Recommendation specs. The Java implementation has not been inspected. The request/response schemas and limits below are proposed contracts; if a documented existing contract conflicts, prefer compatibility via an explicit adapter and record the decision.

### Non-goals

No submission execution, compiler, worker, Docker sandbox, RabbitMQ grading pipeline, matchmaking, Elo updates, user skill scoring, LLM provider, recommendation generation or frontend development. Do not add Elasticsearch, vector search, Kafka or Kubernetes. Do not migrate the existing MongoDB deployment to a replica set merely for this phase.

## 2. Architecture and module structure

```mermaid
flowchart TD
    C[React client / admin] --> G[API Gateway :8080]
    G --> P[Problem Service :8082]
    P --> M[(MongoDB)]
    P --> O[(Private MinIO bucket)]
    P --> R[(Redis public DTO cache)]
    S[Submission Service — Phase 04] -. internal metadata .-> P
    E[Evaluation Service — Phase 05] -. internal manifest and artifacts .-> P
    A[Recommendation Service — Phase 13] -. internal candidate metadata .-> P
```

Problem Service is the sole owner of problem definitions, skill tags, version snapshots and test artifacts. Other services never read its MongoDB or use its MinIO credentials. Evaluation receives data through restricted internal endpoints; Submission and Recommendation receive only the metadata required for their work. MongoDB is authoritative; MinIO stores private immutable bytes; Redis is an optional acceleration layer. The gateway must never expose internal routes.

Adapt this proposed structure to the existing module layout:

```text
backend/problem-service/
  src/main/java/<existing-package>/
    config/             # Mongo, Redis, MinIO, typed settings
    controller/         # public/admin/internal controllers
    domain/             # Problem, ProblemVersion, SkillTag, TestCaseMetadata
    repository/         # Mongo repositories and conditional atomic updates
    service/            # authoring, publishing, query, taxonomy, cache
    storage/            # private artifact storage adapter
    security/           # internal caller authorization + existing JWT security
    dto/request/
    dto/response/
    mapper/
    migration/          # versioned Mongo index/data migrations
    exception/
  src/main/resources/
  src/test/
```

Do not put domain objects, database repositories or service credentials into the shared `common` module. Use constructor injection, typed configuration, small focused services, request/response DTOs and explicit validation. No unnecessary layers or duplicate adapters.

## 3. MongoDB model, indexing and invariants

Use the Problem database from Phase 01; do not add PostgreSQL tables or Liquibase changes for MongoDB domain data. UUIDs are represented as canonical strings in API contracts; use a consistent Mongo representation. Timestamps are UTC instants. Version numbers are positive integers. Skill IDs are stable lowercase slugs (e.g. `dynamic-programming`) to match Phase 13 event payloads.

| Collection | Fields and responsibilities |
|---|---|
| `problems` | `_id`, unique `slug`, lifecycle (`DRAFT`, `PUBLISHED`, `ARCHIVED`), `draftRevision` (monotonic), editable `draft` (title, statement, constraints, difficulty, skillIds, languages, templates, limits, comparison mode, test metadata references), `publishedVersion` (nullable), `committedVersions` (bounded list), `publicSummary` (current published title, normalized title, difficulty, skill IDs, languages), createdAt, updatedAt, publishedAt, archivedAt |
| `problem_versions` | `_id`, problemId, version, immutable snapshot of all judge/public fields, skill labels/tier snapshot, ordered test manifest, publication preparation timestamp, content checksum |
| `tags` | `_id` stable skill slug, label, tier, active, taxonomyVersion, createdAt, updatedAt |
| `test_case_metadata` | `_id` testCaseId, problemId, visibility, input/output artifact keys, SHA-256 checksums, byte lengths, optional public explanation, createdAt; immutable once attached to a draft |
| `schema_migrations` | version, checksum, appliedAt; follow existing migration convention |

Required indexes: unique `problems.slug`; compound `lifecycle, publicSummary.difficulty, publishedAt DESC, _id`; compound `lifecycle, publicSummary.skillIds, publishedAt DESC, _id` (multikey); unique `(problemId, version)` in versions; `test_case_metadata.problemId`; unique tag slug and index `(active,tier,label)`. Add a bounded search index or indexed prefix search on normalized public title. Verify actual query plans and avoid unbounded regex scans. Do not combine multiple array fields in one compound multikey index. Use versioned idempotent index/data migrations with explicit conflict reporting; no automatic destructive schema changes on startup. Run migrations twice in tests; existing data must survive.

### Lifecycle and concurrency

- Creating a problem produces a DRAFT, invisible to regular users. Editing a published problem changes the draft only. Public reads continue returning the last committed published version until explicit publication. Stable problem ID and slug never change after creation.
- Publish requires an expected draft revision (optimistic concurrency). All draft mutations use a conditional update by revision and increment it; conflicting requests receive 409 `STALE_PROBLEM_REVISION`. A publish validates complete metadata, active skill IDs, supported languages/templates, examples, hidden cases and artifact integrity.
- Support Phase 01 standalone MongoDB: insert an immutable prepared snapshot first with unique `(problemId, version)` where version = draftRevision; then atomically update the authoritative problem document using compare-and-set on draftRevision and non-archived lifecycle to set publishedVersion/publicSummary and add the version to committedVersions. Increment draftRevision on successful publish. Version gaps are allowed; do not promise contiguous versions. A retry of the same publish can return the already committed version; distinguish that from a stale different request. Do not modify prepared snapshot contents on retry. A snapshot inserted before a failed CAS is invisible unless its version is in committedVersions. No multi-document atomicity claim. Bound committedVersions to a configurable maximum (default 1000); fail clearly at the limit rather than dropping old versions. Do not prune committed artifacts or versions in this phase.
- Archive atomically changes lifecycle and increments revision. Public queries and candidate API exclude archived items immediately; no new submissions should resolve an archived problem. Previously pinned versions remain accessible to authorized Evaluation callers. DELETE is soft archive, not physical delete. Concurrent publish/archive must never resurrect archived content. Archive is terminal in Phase 03.
- If storage fails mid-upload, no draft may reference incomplete objects. If upload succeeds but attachment fails, document orphan handling; never delete objects referenced by committed versions. A safe admin-only/dry-run orphan report is sufficient; automated destructive cleanup is out of scope.
- Document the snapshot preparation/publish failure recovery procedure. Test concurrent edit/publish/archive, failed writes between snapshot insertion and CAS, and replay of publication requests.

## 4. Functional contracts

### 4.1 Problem fields and validation

| Field | Initial rules |
|---|---|
| title / slug | Title 1–160 chars; slug 1–100 lowercase URL-safe chars, unique and immutable |
| statement / constraints | Required nonblank statement, max 32 KiB; constraints max 8 KiB; Markdown/plain text, no executable HTML |
| difficulty | EASY / MEDIUM / HARD; independent of skill tier |
| skillIds | 1–10 distinct active taxonomy IDs at publication |
| languages | Allowlist PYTHON, CPP, JAVA; nonempty and distinct |
| templates | Exactly one starter template per allowed language; max 16 KiB each |
| timeLimitMs | 100–10000 ms, default 1000; per test execution, not total submission duration |
| memoryLimitMb | 32–1024 MiB, default 256 |
| comparisonMode | EXACT or TRIM_TRAILING_WHITESPACE; define line ending normalization and no implicit numeric tolerance |
| test cases | At publication at least one PUBLIC and one HIDDEN; default maximum 100 per version, deterministic order, no duplicate IDs |

Limits are configurable bounded defaults, not measured guarantees. Use a stdin/stdout execution contract in Phase 03, with starter templates that read stdin and print stdout. Do not implement LeetCode function harnesses or run code here. Sample problems should be original or appropriately licensed; never scrape paid content. Reject unknown/mass-assignment fields on admin writes (including lifecycle, current version, storage keys and internal fields). Validate byte length as well as string length where applicable.

### 4.2 Skill taxonomy

Seed a small idempotent initial taxonomy (stable slug is the skillId); do not insert sample user skill profiles. Use tier labels from the requested Skills UI:

| FUNDAMENTAL | INTERMEDIATE | ADVANCED |
|---|---|---|
| array, string, sorting | hash-table, math, depth-first-search, breadth-first-search, binary-search, two-pointers | dynamic-programming, divide-and-conquer, backtracking, game-theory, trie, union-find, segment-tree, quickselect |

Labels are human-readable (e.g. Dynamic Programming, Hash Table). Admin may create tags, change display label/tier for future drafts and deactivate a tag. Slug/ID is immutable; no hard delete. Deactivated tags cannot be newly attached/published; existing versions retain historical labels/tiers and stable IDs. Published historical metadata is not rewritten. Public catalog tag filter must still match already published problems using stable IDs; candidate API may filter using historical published IDs. Expose active tags for new selections and clearly mark inactive ones in admin queries. Skill mastery is Phase 13; difficulty is not inferred from tier.

### 4.3 API contract

Reuse Phase 01 envelope and pagination: zero-based page, default 20, max 100, invalid bounds return 400; stable sorting with ID tie-break. Use native HTTP statuses. 204 has no body. Public means readable without login in this proposed design; if the existing product requires login, preserve that policy and document it. All writes and draft reads require `ROLE_ADMIN`. Public-facing endpoints expose only the published snapshot, never draft state or private storage metadata.

| Method | Path | Auth | Success |
|---|---|---|---|
| GET | `/api/v1/problems` | Public | 200 paged |
| GET | `/api/v1/problems/{problemId}` | Public | 200 |
| GET | `/api/v1/problems/{problemId}/examples` | Public | 200 |
| GET | `/api/v1/problems/{problemId}/templates/{language}` | Public | 200 |
| GET | `/api/v1/skills` | Public | 200 active taxonomy |
| POST | `/api/v1/problems` | ADMIN | 201 draft |
| PATCH | `/api/v1/problems/{problemId}` | ADMIN | 200 draft |
| DELETE | `/api/v1/problems/{problemId}` | ADMIN | 204 archive |
| GET | `/api/v1/admin/problems` | ADMIN | 200 paged drafts/lifecycle |
| GET | `/api/v1/admin/problems/{problemId}` | ADMIN | 200 authoring DTO |
| POST | `/api/v1/problems/{problemId}/publish` | ADMIN | 200 version |
| POST | `/api/v1/problems/{problemId}/test-cases` | ADMIN | 201 |
| DELETE | `/api/v1/problems/{problemId}/test-cases/{testCaseId}` | ADMIN | 204 draft detach |
| POST | `/api/v1/admin/skills` | ADMIN | 201 |
| PATCH | `/api/v1/admin/skills/{skillId}` | ADMIN | 200 |
| DELETE | `/api/v1/admin/skills/{skillId}` | ADMIN | 204 deactivate |
| GET | `/api/v1/admin/skills` | ADMIN | 200 taxonomy |

Routes with `/api/v1/admin` are scoped additions to the Phase 01 reserved routes; do not add broad catch-all gateway patterns. Preserve `/api/v1/problems/{id}/submissions` for Submission and `/api/v1/users/me/skills` for Recommendation. Never route `/internal/**`, downstream Actuator or Swagger publicly. Add local-only Swagger docs for both public and admin APIs; internal docs are separate and restricted.

List query: `q` normalized title prefix (case insensitive, bounded to 100 chars), `difficulty`, repeatable `skillId` (ANY matching, explicitly documented), `language`, `page`, `size`, `sort` (allowlist `publishedAt,desc`, `title,asc`; add `_id` tie-break). Invalid enum, sort, unsupported query or size => 400. Only published records. Use normalized title projection for indexing; do not interpolate Mongo query operators from user input. No global substring/full-text engine yet.

Example create request:

```json
{
  "slug": "sum-two-integers",
  "title": "Sum Two Integers",
  "statement": "Read two integers and print their sum.",
  "constraints": "-1000000 <= a,b <= 1000000",
  "difficulty": "EASY",
  "skillIds": ["math"],
  "languages": ["PYTHON", "CPP", "JAVA"],
  "templates": {"PYTHON": "# Read input and print the sum\n", "CPP": "// Implement main\n", "JAVA": "// Implement Main\n"},
  "timeLimitMs": 1000,
  "memoryLimitMb": 256,
  "comparisonMode": "TRIM_TRAILING_WHITESPACE"
}
```

Admin responses include draftRevision and status; all edit, publish, archive and test-case attachment mutations take `If-Match: "<draftRevision>"` (or existing equivalent expected revision convention, consistently documented). Missing precondition => 428; stale => 409. Public detail `data` contains `id`, `slug`, `version`, `title`, `statement`, `constraints`, `difficulty`, `skills` (id/label/tier), `languages`, time/memory limits, and public examples; templates may be separate. Public list excludes full statement/templates/examples. Public examples include input/expected output only for PUBLIC cases. Do not expose hidden case counts/IDs, internal manifest, private object keys, storage URLs, credentials or checksums. Public DTOs are an explicit allowlist; never serialize persistence entities.

Use 400 validation, 401 invalid/missing credentials where required, 403 insufficient authorization, 404 nonexistent/unpublished public resource, 409 duplicate slug/stale revision, 413 oversize upload, 415 unsupported media, 422 publication prerequisites missing, 503 authoritative storage temporarily unavailable. Use existing stable error conventions where compatible. Avoid exposing private data in error responses or logging request bodies.

### 4.4 Private test-case storage

Use the Phase 01 private MinIO bucket and existing storage adapter. No anonymous access, public ACL, frontend credentials or direct public download URL. Test-case upload is multipart (`visibility`, `inputFile`, `expectedOutputFile`, optional public explanation; expected revision header). Accept bounded UTF-8 text only; validate strict decoding and size before storage. Suggested max 1 MiB per file, 2 MiB total case, 32 MiB total manifest bytes per version, 100 cases; set multipart and gateway limits accordingly. Do not unpack archives or trust client filenames, MIME types or object keys.

Generate server-owned keys, e.g. `problems/{problemId}/cases/{testCaseId}/input.txt` and `expected.txt`. Use unique immutable IDs; never overwrite committed bytes. Store SHA-256 over exact bytes, length, visibility and order metadata. Stream bounded bytes, close resources, use timeouts. Store input/output before attaching metadata; conditional draft update attaches only valid complete cases. Detach removes draft reference only. Public examples read from authoritative manifest and verified bytes; cap public DTO/cache size, e.g. 64 KiB combined example text at publication. Hidden expected output is never exposed through public APIs. MinIO failure returns bounded 503, not fabricated examples. Do not log contents or credentials.

## 5. Internal APIs and cross-phase integration

Phase 02 defers full machine authentication to Phase 10, so implement a narrow interim mechanism for Phase 03 rather than accepting user JWTs. Separate internal security chain for `/internal/v1/**`: default deny; distinct high-entropy machine bearer credentials for `submission`, `evaluation`, `recommendation` with explicit per-route permissions, configured hashes and constant-time verification. Store/generate secrets outside Git, never use a common admin token, never accept client role or service headers as identity. Missing credentials disables corresponding caller; no auth bypass in local/test. Require private network plus TLS before non-local use; document rotation and replacement by Phase 10 service identity. Do not implement caller business logic in later services now; provide contracts and tests with simulated authorized callers.

| Method / path | Caller | Result |
|---|---|---|
| GET `/internal/v1/problems/{id}/submission-metadata` | Submission | Current published version, difficulty, skillIds, allowed languages and limits; 404 if archived/unpublished |
| GET `/internal/v1/problems/{id}/evaluation-data?version=3` | Evaluation | Required explicit pinned committed version; immutable manifest, comparison mode, limits, allowed languages and version checksums; archived committed version remains readable |
| GET `/internal/v1/problems/{id}/versions/{version}/test-cases/{caseId}/{kind}` | Evaluation | Bounded input or expected bytes, membership validated in committed version, SHA-256/length; kind allowlist input/output |
| POST `/internal/v1/problems/recommendation-candidates` | Recommendation | Published metadata only, bounded candidate list with version and skills |

Manifest item example (internal only): `{ "testCaseId":"<uuid>", "visibility":"HIDDEN", "order":2, "inputSha256":"<hex>", "outputSha256":"<hex>", "inputBytes":5, "outputBytes":2 }`. Worker uses authenticated artifact endpoints; no MinIO credentials or raw storage keys needed. Raw artifact responses use text/plain or octet-stream and no JSON envelope; `Cache-Control: no-store`. Validate problem/version/case association. Return 404 for uncommitted versions and wrong membership. Check stored bytes against checksum before serving or provide checksum to consumer for independent verification (verify on publish and test corruption handling); do not silently return corrupt bytes as valid. This protects Phase 05 reproducibility, not runtime isolation.

Candidate request: `{"skillIds":["array","math"],"difficulties":["EASY","MEDIUM"],"page":0,"size":50}`. Limit size to 50, 20 skill filters; empty lists mean all active published candidates; deterministic ordering. Candidate `data.items`: `problemId`, `problemVersion`, `title`, `difficulty`, `skillIds`, `languages`, `publishedAt`. No private metadata or solved state. Phase 13 excludes solved IDs on its side and calls an LLM later. Candidate results are read directly from MongoDB in Phase 03 and are not cached. Return a deterministic query-scoped `catalogVersion` fingerprint of normalized filters and returned item IDs/versions (canonical ordering and SHA-256); it is not a global monotonic catalog version. Phase 13 must implement a durable global generation or equivalent cross-service invalidation/revalidation before caching recommendations; always revalidate publication and pinned version before presenting stored recommendations. Document this explicit boundary, do not claim a query fingerprint invalidates other pages or external caches. Existing Phase 13 contract can be extended compatibly at that stage.

Phase 04 must resolve and persist version + difficulty + skillIds before queuing a submission; Phase 05 must fetch the pinned version and check artifact integrity; Phase 13 uses snapshot skills from canonical graded events. No cross-service Mongo reads, no user submission fields stored here, no RabbitMQ events required yet.

## 6. Redis cache and consistency

Cache only immutable public detail DTOs, templates and bounded public examples; no admin/internal DTO, user token, hidden test data or private keys. Use explicit JSON serialization and namespace from Phase 01, e.g. `meetcode:problem:public:v1:{problemId}:{version}:detail`. TTL default 300 seconds with optional small jitter, bounded entries, short connection/command timeout. Use version-aware keys and verify authoritative Mongo publication state/current version before reading cache. Do not let an archived or old published version be selected by a stale Redis pointer. Mongo failure fails closed rather than serving potentially archived data. An in-flight read concurrent with archive may complete using the earlier authoritative observation; subsequent reads must see archive. Redis is optional: on Redis failure, use Mongo/MinIO and record a safe metric; distinguish required Mongo/MinIO readiness from degraded cache readiness and document any Phase 01 health change.

After successful publish/archive commit, best-effort evict prior public keys (detail, examples, templates) using known keys, never `FLUSHDB` or blocking key scans. Version keys and authoritative pointer checks guarantee subsequent requests cannot serve old entries even if invalidation fails or a late request repopulates an old key. TTL removes orphaned keys. Draft-only changes do not invalidate published data; tag changes do not rewrite immutable historical snapshots. Search/list and recommendation candidate queries are deliberately uncached in this phase, so they reflect current Mongo state without external invalidation. Phase 13 distributed catalog invalidation is a later concern. Document that cache is not a security boundary and that shared Redis namespaces are not ACLs.

## 7. Detailed implementation tasks

All tasks have owner **AI**. Implement shared dependencies together when needed, but verify each task individually.

### BE-028 — Design Problem Database Schema [AI]

Dependencies: Phase 01 MongoDB, Phase 02 conventions. Implement collections, typed enums, repositories, immutable snapshot model, conditional updates and migration/index runner from Section 3. Choose stable identifiers and deterministic serialization. Include version references and taxonomy IDs without embedding mutable cross-service identities. Document schema and query ownership.

Acceptance criteria:
- Fresh database initializes collections/indexes; repeated migration is safe and reports conflicts.
- Duplicate slug and duplicate `(problemId,version)` fail at database level, including concurrent writes.
- Mongo integration tests verify repository reads, stable IDs and conditional revision updates.
- No relational migration or foreign service database connection added.

### BE-029 — Problem CRUD [AI]

Dependencies: BE-028, Phase 02 RBAC; coordinate BE-037 for public reads. Implement create, patch, archive, admin listing/detail and public listing/detail with distinct DTOs. Add revision preconditions, lifecycle rules, slug normalization and error mapping. Update exact gateway routes with method-aware authorization. No fake public data.

Acceptance criteria:
- Admin can create/edit/archive; anonymous and USER cannot modify; unauthorized draft read is denied.
- Draft never appears in public detail or list. Published edits remain private until publish.
- Duplicate slug and stale update return 409; missing expected revision returns 428.
- Archive hides public item, retains data and never exposes hidden artifacts.

### BE-030 — Skill Tag Management [AI]

Dependencies: BE-028. Seed initial taxonomy using idempotent migration. Implement public active catalog, admin CRUD with deactivate semantics, normalization, tier and label validation. Prevent changing IDs; preserve existing published snapshots. Coordinate tag validation with BE-037; document that historical labels are retained and that a deactivation concurrent with publish is governed by the publish validation observation, not a cross-document transaction.

Acceptance criteria:
- Seed runs twice without duplicates or resetting admin label changes.
- Duplicate normalized skill slug returns 409; invalid tier returns 400; USER cannot write.
- Inactive skill cannot pass new publish validation; old published snapshot still references stable skill ID.
- Taxonomy IDs and tiers match future Recommendation contract.

### BE-031 — Problem Search, Filter and Pagination [AI]

Dependencies: BE-028–030 and committed public summary in BE-037. Implement bounded prefix search and combined filters, deterministic sort, Mongo indexes/projections, page metadata. Validate query inputs and expose only public summary fields. Use escaped prefix expression or equivalent range query; no arbitrary user regex or Mongo operators.

Acceptance criteria:
- Search and combined filters return only published matching problems; archive removes them from next query.
- Invalid page/size/difficulty/sort returns 400; empty list returns 200 with correct metadata.
- Stable ordering for equal titles/dates; query-plan evidence for representative indexed filters included in report.
- Route collision `/api/v1/problems/{id}/submissions` remains owned by future Submission Service.

### BE-032 — Problem Difficulty Management [AI]

Dependencies: BE-028–029. Define EASY/MEDIUM/HARD enum, validate on writes/queries, include in immutable snapshots and public/internal DTOs. Do not derive difficulty from skill tier. Changing difficulty updates draft only until publication.

Acceptance criteria:
- Invalid difficulty is rejected consistently; all three valid values accepted.
- Filtering by difficulty works; published difficulty remains unchanged after draft edits until publish.
- Submission metadata uses the pinned published difficulty, not draft value.

### BE-033 — Language-specific Code Templates [AI]

Dependencies: BE-028–029. Implement templates by language, supported-language allowlist and validation; GET public version-specific template via current published version. Use plain text code (no execution). Document stdin/stdout runner interface and max template size; map unsupported language to a stable error.

Acceptance criteria:
- Publish rejected if template missing for enabled language or supplied for unsupported language.
- Public endpoint returns correct published template; draft edits not exposed; unsupported language returns documented 400/404.
- Public payload contains no runtime secrets, internal harnesses or hidden cases.

### BE-034 — Public and Hidden Test Case Management [AI]

Dependencies: BE-028–029, BE-035 storage adapter. Implement metadata, visibility, deterministic order, attach/detach under optimistic revision. Public example DTO explicitly selects PUBLIC cases. Separate draft admin DTO from worker manifest. Validate counts, combined sizes and publication minimum requirements.

Acceptance criteria:
- Admin can upload and detach cases on draft; a stale request cannot attach to a newer revision.
- Public example response contains no hidden IDs, input, output, object keys or checksums, including error paths.
- Previously published example/hidden case remains unchanged after draft detach or replacement.
- Publish rejected without required public/hidden cases and when limits exceeded.

### BE-035 — Upload Test Cases to MinIO [AI]

Dependencies: Phase 01 private bucket, BE-028. Implement bounded multipart UTF-8 validation, server-owned immutable keys, checksums, storage adapter timeouts and safe failure handling. Reuse restricted credentials. Prevent traversal/overwrite and never grant public access. Record orphan behavior and an optional read-only orphan inspection command.

Acceptance criteria:
- Integration test stores and retrieves exact bytes with matching SHA-256; bucket denies anonymous reads.
- Oversize, malformed UTF-8, invalid kind and non-admin uploads fail appropriately.
- Simulated partial storage failure leaves no attached incomplete case; committed objects are never removed.
- Object store restart/unavailability yields controlled errors; no secrets or file contents in logs.

### BE-036 — Internal Evaluation and Integration APIs [AI]

Dependencies: BE-028, BE-034–035, BE-037, Phase 02 security. Implement four internal endpoints in Section 5, scoped temporary machine authentication and safe DTOs. Document compatibility boundaries and future service identity migration. Add integration tests for valid/invalid machine credentials, ordinary JWT and cross-caller denial. Do not expose these endpoints through gateway.

Acceptance criteria:
- Evaluation may fetch only committed pinned versions and their member artifacts; uncommitted versions return 404.
- Archived problem rejects new submission resolution but prior committed version remains available to Evaluation.
- Submission and Recommendation cannot retrieve hidden cases; no ordinary ADMIN or USER JWT can access internal routes.
- Candidate response contains only published metadata, respects limits and updates after publish/archive; all internal paths inaccessible via gateway.

### BE-037 — Problem Versioning [AI]

Dependencies: BE-028–035; coordinate public queries and internal contracts. Implement immutable prepare/commit protocol, revision CAS, idempotent publish retry, publication validation and archive race handling as defined in Section 3. Use explicit version membership and versioned artifact references. Do not assume Mongo transactions on standalone server.

Acceptance criteria:
- Publish v1; edit draft; public/internal v1 unchanged; publish next version; current version changes while old version remains identical.
- Two concurrent publish requests for same revision commit at most one snapshot; identical retry returns same committed version.
- Failure after prepared insert leaves no externally accessible version; retry or newer draft proceeds safely.
- Concurrent edit/archive does not lose committed history, expose an orphan snapshot or resurrect archive.

### BE-038 — Redis Problem Caching [AI]

Dependencies: BE-029, BE-033–034, BE-037. Implement versioned public DTO keys, configurable TTL, explicit serialization, bounded values and fallback with authoritative pointer check. Exclude draft/admin/internal data. Cache adapter test doubles and real Redis integration tests.

Acceptance criteria:
- First detail request misses; second hits cache; TTL expires in controlled test.
- Redis disabled/unreachable does not break otherwise healthy reads; Mongo unavailable never serves unchecked cached data.
- Cache keys and values contain only allowed public information, no hidden tests or tokens.
- Cache isolation between versions and problem IDs verified; no native Java object serialization.

### BE-039 — Cache Invalidation Strategy [AI]

Dependencies: BE-037–038, BE-036 candidate contract. After successful commit, evict known prior keys best-effort; authoritative version selection prevents stale reuse even on failed eviction. No draft-triggered invalidation; archived records denied before cache lookup. Keep catalog queries live, and document future Phase 13 global catalog invalidation requirement.

Acceptance criteria:
- Publish returns new detail/template/examples; archive returns public 404 despite old cache entries.
- Simulate failed eviction and stale concurrent cache repopulation; subsequent reads use authoritative current version only.
- Search and candidate results reflect new publication/archive without waiting for TTL.
- No `FLUSHDB`, broad key scan or deletion of other service caches; report consistency limitations precisely.

## 8. Configuration and local operations

Reuse actual Phase 01 variables. Add only needed settings, with validated bounds. Names below are proposals to map to existing conventions:

| Variable | Suggested default / policy |
|---|---|
| `PROBLEM_SERVICE_PORT` | 8082 |
| Existing Mongo URI / database | Reuse existing application credentials |
| Existing MinIO endpoint / bucket / access credentials | Private bucket and restricted account |
| Existing Redis settings | Reuse namespace and authentication |
| `PROBLEM_CACHE_TTL_SECONDS` | 300 |
| `PROBLEM_MAX_TEST_CASES` | 100 |
| `PROBLEM_MAX_TEST_FILE_BYTES` | 1048576 |
| `PROBLEM_MAX_VERSION_BYTES` | 33554432 |
| `PROBLEM_MAX_VERSIONS` | 1000 |
| `PROBLEM_INTERNAL_SUBMISSION_TOKEN_HASH` | No default; configured hash only |
| `PROBLEM_INTERNAL_EVALUATION_TOKEN_HASH` | No default; configured hash only |
| `PROBLEM_INTERNAL_RECOMMENDATION_TOKEN_HASH` | No default; configured hash only |

Generate distinct random machine tokens (at least 256 bits) with a local script that never overwrites existing credentials; hashes on Problem Service side and raw tokens only in appropriate caller secret configuration. No real tokens in docs, CLI output, logs or test reports. Set bounded client connect/read times, upload gateway limit and request timeout compatible with bounded file size. Reuse existing correlation ID conventions. Keep Actuator management endpoints private. Mongo and MinIO are required for readiness; Redis outage is explicitly degraded optional dependency for this service. Document Docker Desktop/macOS startup with existing scripts, and show admin credential provisioning using existing Phase 02 mechanism without hardcoding an admin password.

## 9. Test plan and definition of done

Use JUnit, Mockito, MockMvc and Testcontainers consistent with existing project. Use actual standalone MongoDB, Redis and MinIO integration containers (compatible pinned images) or existing isolated test infrastructure; do not require a production database or reuse live volumes. Run all tests with configured auth; no test-only permit-all in production. Verify private MinIO permissions using unauthenticated client. Use deterministic test data, no sleeps for concurrency except bounded await for TTL, and clean only test-owned records/keys/artifacts.

| Scenario | Required result |
|---|---|
| USER creates/edits/uploads/publishes | 403 |
| Anonymous calls admin or internal endpoint | 401 |
| Ordinary JWT (even ADMIN) calls evaluation endpoint | Denied |
| Evaluation machine token calls candidate endpoint | 403 |
| Draft is created | Public 404; not in list |
| Missing template, inactive tag or no hidden test | Publication rejected |
| Published draft edited | Public previous version unchanged |
| Parallel publish/edit/archive | At most one commit per revision; no resurrection |
| Prepared snapshot write followed by failed CAS | Snapshot not externally visible |
| Version archived after submission | Worker can retrieve prior committed version |
| Hidden test accidentally included in mapper | Serialization/security tests fail |
| Wrong case ID/version / artifact checksum mismatch | Denied or controlled integrity error |
| Redis unavailable / invalidation fails | Correct live public version still selected |
| Mongo unavailable | No stale unchecked cache response |
| Candidate lookup after archive | Archived ID absent |
| Gateway internal and management paths | Not routed |

Suggested verification (adapt to actual Maven profiles and scripts; report exact commands and outputs):

```bash
./mvnw -pl problem-service -am clean verify
./mvnw -pl api-gateway -am verify
./mvnw clean verify
```

Run from actual backend reactor root, with Docker available for container tests. If project has separate integration test profile, enable it explicitly. Run local smoke workflow: admin create original simple problem -> add public and hidden cases -> publish -> public list/filter/detail/template -> authorized metadata/manifest/artifact reads -> edit/publish next version -> archive -> check old internal version and candidate exclusion. Use generated test credentials and never expose private data. Verify docs examples against actual implementation. Record failures or unavailable infrastructure; a skipped container test is not a pass.

## 10. Deliverables and final agent report

- Complete runnable Problem Service source and explicit Gateway routes.
- Versioned Mongo migration/index scripts and original taxonomy seed.
- Public/admin/internal OpenAPI contracts; schema/lifecycle and storage documentation.
- Local setup/configuration updates, safe machine credential provisioning and smoke instructions.
- Automated tests and a Phase 03 implementation report (e.g. `docs/PHASE_03_IMPLEMENTATION_REPORT.md`).
- Actual task checklist with status PASS / FAIL / BLOCKED, commands, test counts, changed files and any deviations. Do not fabricate results or claim production readiness.

Implementation order: BE-028 -> BE-030 -> BE-029/032/033 -> BE-035/034 -> BE-037 -> BE-031/036 -> BE-038/039 -> full regression. This dependency order is recommended; all tasks remain required.

- [ ] BE-028 — Problem database schema
- [ ] BE-029 — Problem CRUD
- [ ] BE-030 — Skill tag management
- [ ] BE-031 — Search, filter and pagination
- [ ] BE-032 — Difficulty management
- [ ] BE-033 — Language templates
- [ ] BE-034 — Public/hidden test case management
- [ ] BE-035 — MinIO storage
- [ ] BE-036 — Internal evaluation/integration APIs
- [ ] BE-037 — Problem versioning
- [ ] BE-038 — Redis caching
- [ ] BE-039 — Cache invalidation

Stop after Phase 03. The next milestone is Phase 04 Submission Service (BE-040–BE-053), which consumes the published-version metadata contract. Do not implement it automatically.

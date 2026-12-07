# Phase 05 implementation report

## Preflight

The Phase 05 specification was supplied as a Downloads attachment. The specified path in `docs/` did not exist in the checkout. The attachment was used as the implementation reference. The user's final instruction deferred runtime tests, container builds and VM execution.

The Phase 01–04 specifications, implementation reports and relevant repository code were reviewed. Phase 01 already supplies Java 21, Maven reactor, Spring Boot 3.5.16 and private RabbitMQ provisioning. Phase 02 supplies JWT verification and route controls. Phase 03 exposes committed historical versions and test artifacts with a distinct evaluator machine token. Its actual IDs are UUID strings and its manifest orders cases from zero. Phase 04 owns the result state and emits the canonical graded event. Its execution-data API uses 409 with `SUBMISSION_ALREADY_TERMINAL` for the matching terminal attempt. Its result validator requires a supported failure code for `SYSTEM_ERROR`.

The build exposed two existing import ambiguities. `RefreshTokenRepository` imported both JPA and Spring Data types named `Query`. `SubmissionPipelineIT` imported both Testcontainers types named `Container`. Explicit imports now disambiguate those types.

## Changed files

| Area | Changes |
|---|---|
| Evaluation Service | `backend/evaluation-service/pom.xml`, `.env.example`, profile YAML, service README, and new Java packages for config, domain, HTTP integration, judge, events, Docker sandbox and worker lifecycle |
| Runner sources | `infrastructure/sandbox/{python,cpp,java}/Dockerfile`, shared `runner`, build context allowlist and runner README |
| Broker setup | `infrastructure/rabbitmq/provision.sh` adds the quorum quarantine queue, exchange, binding and evaluator write scope |
| Local setup | `scripts/init-problem-machine-env.sh` and `scripts/init-submission-env.sh` populate the evaluator-owned configuration. `scripts/build-phase05-runners.sh` builds reviewed bases. `scripts/phase05-smoke.sh` runs the local Gateway submission flow. |
| Tests | Evaluation test sources cover strategy selection, comparison, orchestration, HTTP contracts, bounded streams, archive validation, ACK order, broker confirmations and controlled isolated execution |
| Prior-phase build fixes | `backend/user-service/src/main/java/com/meetcode/user/repository/RefreshTokenRepository.java` and `backend/submission-service/src/test/java/com/meetcode/submission/SubmissionPipelineIT.java` |
| Handoff | `docs/phase-05/` architecture, sandbox security, runbook, acceptance checklist and this report |

## Decisions and remaining verification

Docker Java 3.6.0 uses its HttpClient 5 transport and Engine API 1.44. Commons Compress 1.28.0 handles bounded tar transfer and repacking. Native runner image IDs are deployment inputs from builds with reviewed base digests. No runner image IDs, base digests, measurements or throughput numbers were invented. Real consumption defaults to disabled and requires the dedicated daemon and an effective policy probe.

The worker has a single-owner namespace and bounded local recovery. It cannot automatically reconcile running orphan containers or stuck attempts after crashes. Phase 06 owns delayed redrive, durable reconciliation, multi-worker admission and backpressure. Metrics may omit memory for short jobs. Daemon, image, broker, policy and canonical end-to-end behavior still require a controlled runtime check.

## Build and test evidence

Local build used Java 21.0.13 on macOS x86_64 with the repository Maven wrapper.

| Check | Result |
|---|---|
| `./mvnw -B -ntp -DskipTests -pl evaluation-service -am compile` | **PASS** after correcting the dependency declarations and Java thread builder |
| `./mvnw -B -ntp -DskipTests -pl evaluation-service -am test-compile` | **PASS**. Compiled test sources without executing test methods. |
| Initial full-reactor `./mvnw -B -ntp -DskipTests test-compile` attempts | **FAIL** on the prior-phase import ambiguities described above. Both build errors were fixed. |
| Final full-reactor `./mvnw -B -ntp -DskipTests package` | **PASS**, all 11 reactor entries. Built the executable Evaluation Service JAR. |
| Packaged dependency inspection | **PASS**. JAR contains Docker Java core/API/transports 3.6.0, HttpClient 5.5.2 and Commons Compress 1.28.0. |
| `git diff --check`, shell syntax and Python AST parsing | **PASS** |
| Unit, HTTP contract and AMQP integration tests | **NOT RUN** at the user's request |
| Runner image builds, isolated machine, sandbox integration, Gateway smoke and cleanup verification | **NOT RUN** at the user's request. No dedicated daemon was connected or verified. |

The [task checklist](TASK_CHECKLIST.md) keeps runtime acceptance unchecked. See the [runbook](RUNBOOK.md) for local verification commands.

## Bash tooling migration

Local setup, Compose dispatch, service launch, legacy env migration, smoke checks and RabbitMQ provisioning now run in Bash. The host tooling uses OpenSSL and jq. Smoke scripts also use curl and uuidgen. RabbitMQ provisioning runs in a dedicated Alpine image with Bash, curl and jq. The runner image still supplies Python for judging Python submissions.

The migration was checked with Bash syntax validation, temporary environment and credential fixtures, `docker compose config --quiet`, and mocked HTTP for RabbitMQ provisioning and the Phase 05 smoke script. Compose validation exposed malformed nested quotes in the existing MongoDB health check and Redis startup command. The YAML quoting was corrected. No backend tests, live smoke runs, Docker image builds, containers or VM were started for this migration.

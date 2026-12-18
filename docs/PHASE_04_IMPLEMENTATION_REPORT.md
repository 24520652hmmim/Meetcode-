# Phase04 implementation report

## Actual status
FULL_AI code supplied for BE-040..053, including all SELF work. All fourteen tasks are PARTIAL: source implemented, acceptance NOT RUN. The final user instruction explicitly asks for code only and no test execution. No Phase04 build, application, migration, broker/bootstrap, unit/integration or smoke command was run. No passing test counts or runnable/production-readiness claim is made. Automated test sources and test-only evaluator are delivered for later verification.

## Baseline and predecessor state
Read the supplied Phase04 specification in full and inspected existing Phase01/02/03 source, reports, JWT adapters, gateway ownership, DB baseline, API conventions, Problem metadata and broker/env provisioning. Retained Java21, Boot3.5.16, Cloud2025.0.3 and existing Maven family, com.meetcode coordinates, meetcode databases/vhost/bucket/keys and deployed identity configuration. No full roadmap or separate Recommendation specification was present beyond supplied phase docs. Phase01/02/03 acceptance is still unverified; no auth bypass was added to compensate. Their source work and handover docs were retained/completed.

One earlier baseline action before the code-only steering was backend/./mvnw -B -ntp clean verify: BUILD FAILURE after18.806s at security-jwt:testCompile, Jwt.Builder.id unavailable. The fixture was changed to claim("jti",...). No rerun; zero tests ran before that compilation failure. Java21 was observed. Docker client initially could not connect; Docker Desktop launch was attempted before the no-run steering. No Compose, application process or disposable test container was started by the agent. Existing/changed target outputs from that interrupted baseline are not verification evidence. Root is not a Git checkout, so no git diff/commit/push is claimed.

## Implementation decisions
- Additive Submission SQL child, no baseline changeset edit. Own tables/FKs only; source/snapshots private. JPA validates the mapped immutable aggregate; explicit JDBC transactions handle row/advisory locking, quota and SKIP LOCKED. No cross-service DB or MinIO credential access.
- Metadata call outside DB lock; fast idempotency replay before dependency/quota, per-key advisory lock/recheck before atomic new insert. Snapshot remains pinned. Body/source caps, ownership predicates and no-store prevent public source leaks; no ADMIN ownership bypass.
- Requested and graded events stored atomically in outbox, leased one-at-a-time before network send; mandatory + correlated confirms + returns; token-fenced mark/failure; capped retry/FAILED visibility.
- Manual ACK after transaction; normalized inbox fingerprint + aggregate lock + terminal result PK/graded unique index preserve one canonical result/logical grade. SYSTEM_ERROR never grades learner. Unknown/malformed/conflicting deliveries reject; wrong attempts ACK stale; DB retries bounded3, DLQ operational limitations documented.
- Broker bootstrap declares retained future queues and scoped runtime credentials; no future consumers. Java runtimes no longer receive the broad legacy app credential. Legacy local vhost user retained for compatibility, requiring explicit future retirement.
- Submission readiness intentionally excludes Rabbit so durable acceptance works through broker outage below backlog guard. Delivery group/gauges show degradation. Gateway product routes are explicit and defaultoff pending verification.
- No frontend, Docker execution, fake runtime evaluator, battle logic, Elo, AI, provider call or Phase05+ business implementation.

## Evidence matrix
| Group | Intended later command/action | Actual result |
|---|---|---|
| Main/default build | cd backend && ./mvnw clean verify | NOT RUN for Phase04 |
| Unit/security/contracts | Default Surefire *Test sources | NOT RUN |
| PostgreSQL/Rabbit integration | cd backend && ./mvnw -Pintegration verify | NOT RUN |
| Fresh/repeat migration and role isolation | Disposable fixture / migration runner | NOT RUN |
| Real queue/test evaluator | SubmissionPipelineIT | NOT RUN |
| Actual Problem/Gateway smoke | Operator-started services and synthetic account/problem | NOT RUN |
| Scoped topology/ACL, outage, DLQ | Disposable broker tests/operations | NOT RUN |
| OpenAPI/config/secret scan | Local inspection/verification gate | NOT RUN as acceptance checks |

Tests executed in Phase04:0; tests passed:0; no failed or skipped runtime counts fabricated. Test source covers source/privacy contracts, payload validation, ACK ordering, metadata HTTP contract, ownership, idempotency race, pinned job/grade pipeline, duplicate result, SYSTEM_ERROR exclusion, expired/stale lease and terminal conflict. It does not establish complete coverage of every mandatory matrix scenario. Comprehensive failure-injection/process-crash, default quota threshold/rollover, repeated migration, actual scoped ACL behavior and real Gateway-to-Problem-to-Submission end-to-end still require execution/extension before acceptance.

## Remaining limitations
All current source (including prior-phase additions) requires compilation/runtime verification. The corrected baseline compile error does not imply no other errors. Framework support-window limitation from Phase01 retained without version upgrade. Classic Rabbit DLX is not lossless under all broker failures; no HA/exactly-once execution claim. Backlog admission is approximate across replicas; accepted quota is strict per DB window, not whole API DoS protection. Idempotency and inbox/outbox retention are indefinite; no purge policy. Publisher confirm is bounded, but network/client stall behavior and lease margin need actual failure tests. Private TLS/network operations and coordinated machine/key rotation remain deployment work. Metrics are local registry/health data, not configured external alerting. Routes remain opt-in and should only be opened after security review/verification. No actual secret/key/env/bootstrap or persistent data was created/rotated by the agent.

See phase-04/API_CONTRACT.md, SCHEMA_AND_EVENTS.md, OPERATIONS.md and TASK_CHECKLIST.md for exact policies and recovery. The source test-only evaluator is not a deployable worker. The next product milestone remains Phase05; it was not started.

## Changed file inventory
Combined Phase02/03/04 source changes relative to the saved pre-Phase02 authoring baseline; excludes ignored secrets, build outputs, local artifacts and unchanged unrelated files. Imported specification references are listed separately. No existing frontend or legacy source was edited.

- MODIFIED: `.env.example`
- MODIFIED: `.gitignore`
- MODIFIED: `README.md`
- MODIFIED: `backend/api-gateway/pom.xml`
- MODIFIED: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/CorrelationFilter.java`
- MODIFIED: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/GatewayConfiguration.java`
- MODIFIED: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/GatewayErrors.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/ProblemRoutePolicy.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/ProblemUploadLimit.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/SubmissionRoutePolicy.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/SubmissionUploadLimit.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/config/UserRoutePolicy.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/security/AuthOriginFilter.java`
- NEW: `backend/api-gateway/src/main/java/com/meetcode/gateway/security/GatewaySecurityConfiguration.java`
- MODIFIED: `backend/api-gateway/src/main/resources/application.yml`
- NEW: `backend/api-gateway/src/test/java/com/meetcode/gateway/GatewaySecurityIT.java`
- NEW: `backend/api-gateway/src/test/java/com/meetcode/gateway/config/ProblemRoutePolicyTest.java`
- NEW: `backend/api-gateway/src/test/java/com/meetcode/gateway/config/SubmissionRoutePolicyTest.java`
- NEW: `backend/api-gateway/src/test/java/com/meetcode/gateway/config/UserRoutePolicyTest.java`
- MODIFIED: `backend/battle-service/pom.xml`
- MODIFIED: `backend/battle-service/src/main/java/com/meetcode/battle/Application.java`
- MODIFIED: `backend/battle-service/src/main/java/com/meetcode/battle/config/RequestIdFilter.java`
- MODIFIED: `backend/battle-service/src/main/resources/application.yml`
- NEW: `backend/battle-service/src/test/java/com/meetcode/battle/DirectJwtSecurityTest.java`
- MODIFIED: `backend/evaluation-service/src/main/java/com/meetcode/evaluation/config/RequestIdFilter.java`
- MODIFIED: `backend/evaluation-service/src/main/resources/application.yml`
- MODIFIED: `backend/pom.xml`
- MODIFIED: `backend/problem-service/pom.xml`
- MODIFIED: `backend/problem-service/src/main/java/com/meetcode/problem/config/OpenApiConfiguration.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/config/ProblemSecurityConfiguration.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/config/ProblemSettings.java`
- MODIFIED: `backend/problem-service/src/main/java/com/meetcode/problem/config/RequestIdFilter.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/controller/ProblemAdminController.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/controller/ProblemInternalController.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/controller/ProblemPublicController.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/domain/ProblemModels.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/dto/request/ProblemRequests.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/dto/response/ProblemResponses.java`
- MODIFIED: `backend/problem-service/src/main/java/com/meetcode/problem/exception/GlobalExceptionHandler.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/migration/ProblemMigrations.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/repository/ProblemStore.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/security/InternalSettings.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/security/MachineAuthenticationFilter.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/service/ProblemAuthoringService.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/service/ProblemPublishingService.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/service/ProblemQueryService.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/service/ProblemRules.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/service/PublicProblemCache.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/service/TaxonomyService.java`
- NEW: `backend/problem-service/src/main/java/com/meetcode/problem/storage/ArtifactStorage.java`
- MODIFIED: `backend/problem-service/src/main/resources/application-local.yml`
- MODIFIED: `backend/problem-service/src/main/resources/application-production.yml`
- MODIFIED: `backend/problem-service/src/main/resources/application-test.yml`
- MODIFIED: `backend/problem-service/src/main/resources/application.yml`
- NEW: `backend/problem-service/src/main/resources/mongo/V0001__problem_catalog.txt`
- NEW: `backend/problem-service/src/test/java/com/meetcode/problem/DirectJwtSecurityTest.java`
- NEW: `backend/problem-service/src/test/java/com/meetcode/problem/ProblemServiceIT.java`
- NEW: `backend/problem-service/src/test/java/com/meetcode/problem/service/ProblemRulesTest.java`
- NEW: `backend/problem-service/src/test/java/com/meetcode/problem/storage/ArtifactStorageTest.java`
- MODIFIED: `backend/recommendation-service/pom.xml`
- MODIFIED: `backend/recommendation-service/src/main/java/com/meetcode/recommendation/Application.java`
- MODIFIED: `backend/recommendation-service/src/main/java/com/meetcode/recommendation/config/RequestIdFilter.java`
- MODIFIED: `backend/recommendation-service/src/main/resources/application.yml`
- NEW: `backend/recommendation-service/src/test/java/com/meetcode/recommendation/DirectJwtSecurityTest.java`
- NEW: `backend/security-jwt/pom.xml`
- NEW: `backend/security-jwt/src/main/java/com/meetcode/security/jwt/AccessTokenValidator.java`
- NEW: `backend/security-jwt/src/main/java/com/meetcode/security/jwt/JwtSettings.java`
- NEW: `backend/security-jwt/src/main/java/com/meetcode/security/jwt/JwtVerification.java`
- NEW: `backend/security-jwt/src/main/java/com/meetcode/security/jwt/TrustedKeys.java`
- NEW: `backend/security-jwt/src/test/java/com/meetcode/security/jwt/AccessTokenValidatorTest.java`
- NEW: `backend/security-mvc/pom.xml`
- NEW: `backend/security-mvc/src/main/java/com/meetcode/security/mvc/ResourceServerConfiguration.java`
- NEW: `backend/security-mvc/src/main/java/com/meetcode/security/mvc/SecurityResponses.java`
- MODIFIED: `backend/submission-service/pom.xml`
- MODIFIED: `backend/submission-service/src/main/java/com/meetcode/submission/config/OpenApiConfiguration.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/config/OutboxHealthConfiguration.java`
- MODIFIED: `backend/submission-service/src/main/java/com/meetcode/submission/config/RequestIdFilter.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/config/SubmissionHttpLimits.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/config/SubmissionMessagingConfiguration.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/config/SubmissionSecurityConfiguration.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/config/SubmissionSettings.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/config/SubmissionTransactions.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/controller/ExecutionDataController.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/controller/SubmissionController.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/domain/Submission.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/domain/SubmissionTypes.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/dto/SubmissionDtos.java`
- MODIFIED: `backend/submission-service/src/main/java/com/meetcode/submission/exception/GlobalExceptionHandler.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/integration/messaging/ConfirmedPublisher.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/integration/messaging/EvaluationConsumer.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/integration/messaging/EvaluationProtocol.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/integration/messaging/Events.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/integration/problem/ProblemMetadataClient.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/outbox/OutboxRelay.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/outbox/OutboxRepository.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/repository/SubmissionRepository.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/security/EvaluationMachineFilter.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/security/SubmissionBodyFilter.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/service/EvaluationResultService.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionAcceptanceWriter.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionQuota.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionReadService.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionRules.java`
- NEW: `backend/submission-service/src/main/java/com/meetcode/submission/service/SubmissionService.java`
- MODIFIED: `backend/submission-service/src/main/resources/application.yml`
- NEW: `backend/submission-service/src/main/resources/db/changelog/changes/002-submission-pipeline.sql`
- MODIFIED: `backend/submission-service/src/main/resources/db/changelog/db.changelog-master.yaml`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/DirectJwtSecurityTest.java`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/SubmissionPipelineIT.java`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/fixture/TestEvaluator.java`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/integration/messaging/EvaluationConsumerTest.java`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/integration/messaging/EvaluationProtocolTest.java`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/integration/problem/ProblemMetadataClientTest.java`
- NEW: `backend/submission-service/src/test/java/com/meetcode/submission/service/SubmissionRulesTest.java`
- NEW: `backend/submission-service/src/test/resources/phase04-init.sql`
- MODIFIED: `backend/user-service/pom.xml`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/config/AuthCryptographyConfiguration.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/config/AuthSettings.java`
- MODIFIED: `backend/user-service/src/main/java/com/meetcode/user/config/OpenApiConfiguration.java`
- MODIFIED: `backend/user-service/src/main/java/com/meetcode/user/config/RequestIdFilter.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/config/UserSecurityConfiguration.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/controller/AuthController.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/controller/UserController.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/domain/RatingHistory.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/domain/RefreshToken.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/domain/Role.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/domain/User.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/domain/UserStatus.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/request/LoginRequest.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/request/PasswordValidator.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/request/ProfilePatchRequest.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/request/RegisterRequest.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/request/ValidPassword.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/response/LoginUser.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/response/OwnProfile.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/response/PublicProfile.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/response/RatingHistoryResponse.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/dto/response/TokenResponse.java`
- MODIFIED: `backend/user-service/src/main/java/com/meetcode/user/exception/GlobalExceptionHandler.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/exception/InvalidRefreshTokenException.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/mapper/UserMapper.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/repository/RatingHistoryRepository.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/repository/RefreshTokenRepository.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/repository/RoleRepository.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/repository/UserRepository.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/security/AuthMutationFilter.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/security/AuthRateLimiter.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/security/JwtIssuer.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/security/PasswordPolicy.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/security/RefreshCookies.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/security/RefreshSecrets.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/AuthSession.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/AuthenticationService.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/IdentityRules.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/ProfileService.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/RatingReadService.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/RefreshResult.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/RegistrationService.java`
- NEW: `backend/user-service/src/main/java/com/meetcode/user/service/SessionService.java`
- MODIFIED: `backend/user-service/src/main/resources/application-local.yml`
- MODIFIED: `backend/user-service/src/main/resources/application-test.yml`
- MODIFIED: `backend/user-service/src/main/resources/application.yml`
- NEW: `backend/user-service/src/main/resources/db/changelog/changes/002-user-auth.sql`
- MODIFIED: `backend/user-service/src/main/resources/db/changelog/db.changelog-master.yaml`
- NEW: `backend/user-service/src/test/java/com/meetcode/user/AuthenticationIT.java`
- NEW: `backend/user-service/src/test/java/com/meetcode/user/RbacFixtureConfiguration.java`
- NEW: `backend/user-service/src/test/java/com/meetcode/user/mapper/UserMapperTest.java`
- NEW: `backend/user-service/src/test/java/com/meetcode/user/security/AuthRateLimiterTest.java`
- NEW: `backend/user-service/src/test/java/com/meetcode/user/security/PasswordPolicyTest.java`
- NEW: `backend/user-service/src/test/java/com/meetcode/user/security/RefreshCookiesTest.java`
- NEW: `backend/user-service/src/test/resources/phase02-init.sql`
- NEW: `docs/MeetCode_Phase_03_Implementation_Spec.md`
- NEW: `docs/MeetCode_Phase_04_Implementation_Spec.md`
- NEW: `docs/PHASE_03_IMPLEMENTATION_REPORT.md`
- NEW: `docs/phase-02/API_CONTRACT.md`
- NEW: `docs/phase-02/IMPLEMENTATION_REPORT.md`
- NEW: `docs/phase-02/SECURITY_DESIGN.md`
- NEW: `docs/phase-02/TASK_CHECKLIST.md`
- NEW: `docs/phase-03/API_CONTRACT.md`
- NEW: `docs/phase-03/SCHEMA_AND_OPERATIONS.md`
- NEW: `docs/phase-03/TASK_CHECKLIST.md`
- NEW: `docs/phase-04/API_CONTRACT.md`
- NEW: `docs/phase-04/OPERATIONS.md`
- NEW: `docs/phase-04/SCHEMA_AND_EVENTS.md`
- NEW: `docs/phase-04/TASK_CHECKLIST.md`
- NEW: `docs/phase-04/events/evaluation.completed.v1.schema.json`
- NEW: `docs/phase-04/events/evaluation.started.v1.schema.json`
- NEW: `docs/phase-04/events/submission.graded.v1.schema.json`
- NEW: `docs/phase-04/events/submission.requested.v1.schema.json`
- MODIFIED: `infrastructure/docker-compose.yml`
- MODIFIED: `infrastructure/rabbitmq/provision.py`
- NEW: `scripts/init-auth-env.py`
- NEW: `scripts/init-auth-env.sh`
- MODIFIED: `scripts/init-local-env.py`
- NEW: `scripts/init-problem-machine-env.py`
- NEW: `scripts/init-problem-machine-env.sh`
- NEW: `scripts/init-submission-env.py`
- NEW: `scripts/init-submission-env.sh`
- MODIFIED: `scripts/local-env.py`
- MODIFIED: `scripts/phase01-smoke.py`
- NEW: `scripts/phase02-smoke.py`
- NEW: `scripts/phase02-smoke.sh`
- NEW: `docs/PHASE_04_IMPLEMENTATION_REPORT.md` (this report)
- REFERENCES: supplied Phase02/03/04 specification copies in docs; original Downloads files unchanged.

- MODIFIED: `docs/ARCHITECTURE.md` (cross-phase ownership addendum)
- MODIFIED: `docs/phase-01/VERSIONS.md` (Boot-managed Phase04 additions)

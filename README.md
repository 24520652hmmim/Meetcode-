# MeetCode
Java 21 / Spring Boot / Maven microservices foundation with Phase02 authentication, Phase03 Problem authoring/catalog and Phase04 durable asynchronous submissions. No frontend was modified. No compiler, Docker judge, Battle or AI product logic is implemented.

Source is supplied for review. Runtime acceptance is unverified: the user requested code-only delivery. A brief earlier baseline build failed at a test compilation API call, which was corrected without rerunning. No passing build or test result is claimed.

Local preparation (commands provided for later use, not executed):

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
./scripts/dev-up.sh
(cd backend && ./mvnw -Dmaven.test.skip=true package)
./scripts/run-service.sh user-service
# Other service wrappers run in separate terminals.
```

Run Problem, Submission and Gateway with their wrappers as needed. Gateway product routes are explicitly gated off until reviewed verification: AUTH_USER_ROUTES_ENABLED, PROBLEM_ROUTES_ENABLED, SUBMISSION_ROUTES_ENABLED. Configure those in backend/api-gateway/.env and restart Gateway after acceptance. Source/test config does not contain a permit-all production bypass.

- [Phase01 local setup](docs/phase-01/LOCAL_SETUP.md)
- [Phase02 API/security/report](docs/phase-02/IMPLEMENTATION_REPORT.md)
- [Phase03 Problem API](docs/phase-03/API_CONTRACT.md), [operations](docs/phase-03/SCHEMA_AND_OPERATIONS.md), [report](docs/PHASE_03_IMPLEMENTATION_REPORT.md)
- [Phase04 Submission API](docs/phase-04/API_CONTRACT.md), [operations](docs/phase-04/OPERATIONS.md), [schema/events](docs/phase-04/SCHEMA_AND_EVENTS.md), [report/checklist](docs/PHASE_04_IMPLEMENTATION_REPORT.md)

Each app now owns its own env/template/gitignore/startup file; infrastructure has its own env. No aggregate root env is used. See [independent environment layout](docs/ENVIRONMENT_LAYOUT.md). Existing scoped env files are preserved by init-local-env; invoke the later upgrade scripts explicitly. Private keys, .env, caller tokens and build outputs are ignored. No application automatically generates keys, tokens or users on startup. Provisioning never deletes volumes or existing queues. All optional verification commands are documented in the reports; none were rerun after the code-only instruction.

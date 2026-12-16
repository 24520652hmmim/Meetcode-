# MeetCode

MeetCode is a coding practice app with a React frontend and Java 21 Spring Boot services. The local stack includes authentication, a problem catalog, problem authoring and asynchronous submissions. Phase 05 adds a Docker-based evaluator for Python, C++ and Java on a dedicated Linux judge.

## Run locally

**Already set up?** Open Docker Desktop, then run `./scripts/dev-up.sh` from the MeetCode repository root. Start the [backend services in separate terminals](#2-build-and-start-the-backend), then run `npm run dev` from `frontend/`. Open [http://localhost:5173](http://localhost:5173). Rebuild the backend if you changed Java code.

Follow the steps below for a first-time setup.

Install Java 21, Docker with Compose v2, Bash, OpenSSL, jq, and Node.js 22.12 or newer with npm. On macOS, open Docker Desktop and wait for `docker info` to succeed. Run the following from the repository root.

### 1. Initialize configuration and start infrastructure

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
./scripts/dev-up.sh
./scripts/compose.sh ps
```

The initializers create the infrastructure and service-owned `.env` files, JWT keys, and internal credentials. The startup script builds the local MinIO image, starts all five infrastructure services, and provisions databases, broker topology and the artifact bucket. The first run downloads Docker images and compiles MinIO, so it can take several minutes.

| Infrastructure | Default host port |
| --- | --- |
| PostgreSQL | 5432 |
| MongoDB | 27017 |
| Redis | 6379 |
| RabbitMQ | 5672, management UI at 15672 |
| MinIO | 9000, console at 9001 |

If an existing PostgreSQL or MongoDB instance occupies a default port, set a free host port in `infrastructure/.env` and use that same port in the affected `backend/<module>/.env` files. The Docker container ports stay at their defaults. See the [local infrastructure guide](docs/phase-01/LOCAL_SETUP.md) and [environment layout](docs/ENVIRONMENT_LAYOUT.md).

### 2. Build and start the backend

Check that `java -version` reports Java 21. On macOS, select it with `export JAVA_HOME=$(/usr/libexec/java_home -v 21)` and `export PATH="$JAVA_HOME/bin:$PATH"` in the build and service terminals.

```bash
(cd backend && ./mvnw -B -ntp -DskipTests package)
```

Set these existing entries in `backend/api-gateway/.env` for local use:

```dotenv
AUTH_USER_ROUTES_ENABLED=true
PROBLEM_ROUTES_ENABLED=true
SUBMISSION_ROUTES_ENABLED=true
```

For the web app with queued submissions, start these four services. Run each command in a separate terminal from the repository root:

```bash
./scripts/run-service.sh user-service
./scripts/run-service.sh problem-service
./scripts/run-service.sh submission-service
./scripts/run-service.sh api-gateway
```

The Gateway listens on `8080`. User, Problem and Submission use `8081`, `8082` and `8083`.

To run all seven backend processes, also start these three in separate terminals:

```bash
./scripts/run-service.sh evaluation-service
./scripts/run-service.sh battle-service
./scripts/run-service.sh recommendation-service
```

They listen on `8084`, `8085` and `8086` respectively. Battle rooms and matchmaking are opt-in. Follow the [Phase 07 setup](docs/phase-07/BATTLE_AND_MATCHMAKING.md) to provision the machine credentials and enable the API. With the default `EVALUATION_ENABLED=false`, Evaluation starts its management endpoint only. To consume and judge submissions, follow [Real evaluation](#real-evaluation).

For battle start and private submission status updates over STOMP, follow the [Phase 08 WebSocket setup](docs/phase-08/BATTLE_REALTIME.md).

For Battle's service credentials, Gateway Redis quotas and private TLS deployment settings, see the [Phase 10 security guide](docs/phase-10/GATEWAY_AND_SECURITY.md).

Verify that the Gateway is ready and the Problem API returns a successful response:

```bash
curl -fsS http://127.0.0.1:8080/actuator/health/readiness
curl -fsS http://127.0.0.1:8080/api/v1/problems
```

### 3. Start the frontend

```bash
cd frontend
[ -f .env ] || cp .env.example .env
```

Set the existing entries in `frontend/.env` to use the local backend with queued submissions:

```dotenv
VITE_DEMO_FEATURES=false
VITE_SUBMISSION_MODE=queued-only
```

```bash
npm ci
npm run dev
```

Open [http://localhost:5173](http://localhost:5173). Use `localhost` to match the default auth origin configured by Gateway and User Service. Vite proxies `/api` to the local Gateway on port `8080`.

### Real evaluation

With `queued-only`, submissions are queued until an evaluator is available. For real verdicts, follow the [Phase 05 runbook](docs/phase-05/RUNBOOK.md) to prepare a dedicated Linux judge and its runner images, configure evaluation, and start the worker. Then set `VITE_SUBMISSION_MODE=evaluation` and restart Vite.

### Stop the local stack

Stop the Java services and Vite with Ctrl+C in their respective terminals. From the repository root run `./scripts/dev-down.sh` to stop the infrastructure and retain its Docker volumes. For startup diagnostics, use `./scripts/compose.sh ps -a` and `./scripts/compose.sh logs --tail=80 <service>`.

If the services were launched in the background with the macOS labels `local.meetcode.*`, their logs are in `~/Library/Logs/MeetCode/`. See running jobs with `launchctl list | grep local.meetcode` and stop an individual job with `launchctl remove local.meetcode.<service>` (use `frontend` for Vite).

## Additional documentation

- [Authentication setup and security](docs/phase-02/IMPLEMENTATION_REPORT.md)
- [Problem API](docs/phase-03/API_CONTRACT.md)
- [Submission API and operations](docs/phase-04/OPERATIONS.md)
- [Evaluation architecture](docs/phase-05/ARCHITECTURE.md)

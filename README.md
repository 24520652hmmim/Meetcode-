# MeetCode

MeetCode is an algorithm-practice platform. Users can register, browse problems, write and submit solutions in Python, C++, or Java, and review their submission history. Administrators can manage problems, problem versions, and test cases.

The backend also supports competitive battle rooms, Elo-based matchmaking, leaderboards, and skill-based practice recommendations. When configured, Gemini can rerank recommendation results. The rule-based recommendation mode works without Gemini.

The frontend is built with React, TypeScript, Vite, and Monaco Editor. The backend uses Java 21, Spring Boot, Spring Cloud Gateway, and the Maven Wrapper. The frontend sends API requests through the Gateway. The Submission Service publishes evaluation jobs to RabbitMQ. When an evaluation judge is enabled, the Evaluation Service uses the problem version pinned to each submission, runs the submitted code against its test cases in a sandbox, and publishes the result back through RabbitMQ.

## Run locally

After completing the one-time setup, start Docker Desktop, run `./scripts/dev-up.sh`, start the backend services you need, and then run `npm run dev` from `frontend/`. Open **[http://localhost:5173](http://localhost:5173)** in your browser.

### Prerequisites

Install or make the following tools available:

- **Java 21**
- **Node.js 22.12 or later** and npm
- **Docker Compose v2**
- **Bash**
- **OpenSSL**
- **jq**
- **curl**

On macOS, start Docker Desktop and wait for `docker info` to return server information before running the setup commands. On Windows, run the Bash commands from WSL with Docker integration enabled.

Unless a command explicitly changes directories, run it from the repository root.

### 1. Configure and start the infrastructure

Run the initialization scripts to create local configuration, then start the infrastructure:

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
./scripts/dev-up.sh
./scripts/compose.sh ps
```

The initialization scripts create separate `.env` files for the services, a JWT signing key, and internal service credentials. They preserve existing local configuration instead of replacing it. The `dev-up.sh` script starts the five infrastructure services with Docker Compose and initializes the databases, RabbitMQ queues, and MinIO bucket. The first run may take several minutes while Docker downloads images and builds the MinIO image.

Infrastructure settings are stored in `infrastructure/.env`. Each backend service reads its configuration from `backend/<service>/.env`. If the default PostgreSQL or MongoDB host port is already in use, change the host port in `infrastructure/.env` and update the corresponding connection port in each service that uses it. Keep local keys and passwords in local environment files; do not commit them.

See [Environment configuration](docs/ENVIRONMENT_LAYOUT.md) for details about which settings belong to each file.

### 2. Build and start the backend

On macOS, select Java 21 in both the build terminal and each service terminal if the machine's default Java version is different:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
```

Build all backend modules from the repository root:

```bash
(cd backend && ./mvnw -B -ntp -DskipTests package)
```

In `backend/api-gateway/.env`, set the following **existing** variables to enable the authentication, problem, and submission APIs:

```dotenv
AUTH_USER_ROUTES_ENABLED=true
PROBLEM_ROUTES_ENABLED=true
SUBMISSION_ROUTES_ENABLED=true
```

Start each service in its own terminal, running the commands from the repository root:

```bash
./scripts/run-service.sh user-service
./scripts/run-service.sh problem-service
./scripts/run-service.sh submission-service
./scripts/run-service.sh api-gateway
```

To run all seven backend processes, open three additional terminals and start the remaining services:

```bash
./scripts/run-service.sh evaluation-service
./scripts/run-service.sh battle-service
./scripts/run-service.sh recommendation-service
```

Optional APIs require the corresponding service and Gateway feature flags. After changing a flag, restart the service whose configuration changed.

| Feature | Local setup |
| --- | --- |
| Battle rooms and matchmaking | Run `./scripts/init-battle-env.sh`. Set `BATTLE_ENABLED` in the Battle Service and `BATTLE_ROUTES_ENABLED` in the Gateway. See the [Battle and matchmaking guide](docs/phase-07/BATTLE_AND_MATCHMAKING.md). |
| Real-time battle updates over WebSocket | Set `BATTLE_REALTIME_ENABLED` in both the Battle and Submission Services, and set `BATTLE_REALTIME_ROUTES_ENABLED` in the Gateway. See the [WebSocket guide](docs/phase-08/BATTLE_REALTIME.md). |
| Elo ratings and leaderboards | Set `USER_RATING_ENABLED` and `USER_LEADERBOARD_ENABLED` in the User Service. See the [rating history documentation](docs/phase-09/BE-122-rating-history.md). |
| Skill profiles and recommendations | Set `RECOMMENDATION_ENABLED` in the Recommendation Service and `RECOMMENDATION_ROUTES_ENABLED` in the Gateway. See the [recommendations and Gemini guide](docs/phase-13/RECOMMENDATIONS.md). |
| Code evaluation | By default, the Evaluation Service exposes management endpoints only. To receive actual verdicts, configure a dedicated Linux judge and runner images as described in the [Evaluation runbook](docs/phase-05/RUNBOOK.md). |

### 3. Start the frontend

From the repository root, create the local frontend environment file if it does not already exist:

```bash
cd frontend
[ -f .env ] || cp .env.example .env
```

In `frontend/.env`, set the following values to use the local API:

```dotenv
VITE_API_BASE_URL=/api/v1
VITE_DEMO_FEATURES=false
VITE_SUBMISSION_MODE=queued-only
GATEWAY_TARGET=http://127.0.0.1:8080
```

Install the frontend dependencies and start the Vite development server:

```bash
npm ci
npm run dev
```

Open **[http://localhost:5173](http://localhost:5173)**. Use the `localhost` hostname so the browser origin matches the default authentication configuration. Vite proxies `/api` requests to the Gateway.

- `queued-only` allows users to submit code and track it in the queue. Submissions remain pending until an evaluation worker is available. Once the judge is ready, set `VITE_SUBMISSION_MODE=evaluation` and restart Vite to enable evaluation mode.
- The Battle, Leaderboard, and AI Practice pages call the backend APIs through the Gateway. Enable the relevant backend services and feature flags from step 2. Recommendations continue to use the rule-based mode when Gemini is not configured.

### 4. Add practice problems

A new environment may have an empty problem catalog. An administrator can create and publish problems at `/admin/problems`.

The repository also includes **7,500 input/output pairs for 75 Blind 75 problems** in [seeds/blind75/cases](seeds/blind75/cases). Follow the [Blind 75 import guide](seeds/blind75/README.md) to load this data. The importer requires an account with the `ADMIN` role.

The editors for imported Blind 75 problems open with an empty solution. Users are expected to write a program that reads from standard input and writes its answer to standard output. If problem versions with starter code have already been seeded, use `--templates-only` to remove the starter code while preserving the existing test cases.

If you do not yet have an administrator account, see the [local access operations guide](docs/phase-04/OPERATIONS.md).

## Local service addresses

### Backend services

| Service | Default port | Responsibility |
| --- | ---: | --- |
| API Gateway | 8080 | Routes public API requests and handles JWT validation, CORS, and request rate limits |
| User Service | 8081 | Authentication, user profiles, Elo ratings, and leaderboards |
| Problem Service | 8082 | Problem catalog, problem versions, and test-case metadata |
| Submission Service | 8083 | Stores submissions, publishes jobs to RabbitMQ, and returns submission status |
| Evaluation Service | 8084 | Evaluates submissions on a dedicated judge and publishes results |
| Battle Service | 8085 | Battle rooms, matchmaking, deadlines, and battle results |
| Recommendation Service | 8086 | Skill profiles and practice recommendations |

### Docker infrastructure

| Infrastructure service | Default host port | Purpose |
| --- | --- | --- |
| PostgreSQL | `5432` | Databases for the User, Submission, Battle, and Recommendation Services |
| MongoDB | `27017` | Problem statements, problem versions, and references to test-case data |
| Redis | `6379` | Caching, rate limiting, matchmaking queues, and leaderboards |
| RabbitMQ | `5672` for applications; [`15672`](http://localhost:15672) for the management UI | Transfers evaluation jobs and events between services |
| MinIO | `9000` for the S3 API; [`9001`](http://localhost:9001) for the console | Stores test-case input and expected-output files |

The actual infrastructure host ports are configured in `infrastructure/.env`. Use the corresponding local administrator credentials from that file to sign in to the RabbitMQ management UI and MinIO Console.

## Verify the setup and stop services

Use these commands to inspect the infrastructure, view RabbitMQ logs, check Gateway readiness, and request the problem catalog through the frontend proxy:

```bash
./scripts/compose.sh ps -a
./scripts/compose.sh logs --tail=80 rabbitmq
curl -fsS http://localhost:8080/actuator/health/readiness
curl -fsS http://localhost:5173/api/v1/problems
```

Troubleshooting tips:

- If Docker cannot connect to its daemon, start Docker Desktop and confirm that `docker info` can reach the server.
- If the web app displays `502`, check that the Gateway is running on port 8080, the target backend service is running, and `GATEWAY_TARGET` points to the Gateway.
- If sign-in or registration returns `403`, open the app at `http://localhost:5173` and check `AUTH_ALLOWED_ORIGINS` in both the Gateway and User Service.
- If a submission remains pending, check that the Evaluation worker is running and that the judge is configured as described in the [Evaluation runbook](docs/phase-05/RUNBOOK.md).

When running Maven and Vite directly on the host, stop each process with `Ctrl+C`. Then run `./scripts/dev-down.sh` to stop the infrastructure while preserving data in Docker volumes.

### Run the frontend and backend in Docker

If the machine has a locally configured `.local/docker-app/compose.yml`, the frontend and all seven backend services run in the `meetcode-app` Docker Compose project, while infrastructure runs in the `meetcode` project. This Compose configuration is generated for the local machine and is not included as a standard configuration for a fresh checkout. For a fresh checkout, follow the setup steps above. Rebuild the JAR files using step 2 after changing backend code.

```bash
# Start the infrastructure, then start the frontend and backend
./scripts/dev-up.sh
docker compose -f .local/docker-app/compose.yml up -d

# Check service status and logs
docker compose -f .local/docker-app/compose.yml ps -a
docker compose -f .local/docker-app/compose.yml logs --tail=80 frontend api-gateway

# Stop the application first, then stop the infrastructure
docker compose -f .local/docker-app/compose.yml down
./scripts/dev-down.sh
```

## Repository structure

- [`frontend/`](frontend/) contains the React user interface and Vite configuration.
- [`backend/`](backend/) contains the Maven reactor and backend service modules.
- [`infrastructure/`](infrastructure/) contains Docker Compose configuration, initialization files, and sandbox images.
- [`scripts/`](scripts/) contains setup, startup, and problem-import commands.
- [`docs/`](docs/) contains design documents, API contracts, and phase-specific documentation. Start with the [Problem API contract](docs/phase-03/API_CONTRACT.md), [Submission operations guide](docs/phase-04/OPERATIONS.md), or [Gateway and security guide](docs/phase-10/GATEWAY_AND_SECURITY.md).

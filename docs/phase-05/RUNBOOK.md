# Local setup and verification

## Application stack

1. Initialize the repository's local environment and machine credentials with `scripts/init-local-env.sh`, `scripts/init-auth-env.sh`, `scripts/init-problem-machine-env.sh` and `scripts/init-submission-env.sh`. Initialize infrastructure with `scripts/dev-up.sh`. For an existing local broker, run `scripts/reprovision.sh` to add quarantine topology and update the evaluator ACL. Runtime credentials are scoped to the existing request queue and evaluation/quarantine exchanges.
2. Use the Phase 02–04 setup for User, Problem, Submission and Gateway. Enable the intended local Gateway routes for auth, problems and submissions. Leave the Submission relay and result consumer enabled. Phase 04's fake evaluator lives in its tests.
3. Package the worker with Java 21 from `backend` using `./mvnw -B -ntp -DskipTests -pl evaluation-service -am package`. Copy the worker JAR and its own config to the dedicated judge or approved private control host. Keep Problem/Submission ports and RabbitMQ private. Use private TLS endpoints for HTTP and RabbitMQ TLS off the local isolated test network. The RabbitMQ TLS settings can be provided through Spring Boot properties when starting the JAR.

## Isolated judge

1. Provision a dedicated Linux machine or disposable VM with a native amd64 or arm64 Docker Engine, cgroup v2, memory swap accounting, AppArmor enforcement and the built-in seccomp profile. Configure the daemon label `com.meetcode.judge=phase05-local` in the dedicated daemon's configuration, with `phase05-local` matching `EVALUATION_SANDBOX_NAMESPACE`. Reserve at least 1152 MiB per slot plus at least 512 MiB additional machine memory and at least one logical CPU per slot. The judge validates declared budget against daemon resources.
2. Select approved digest-pinned bases as `MEETCODE_PYTHON_BASE=python:3.12-slim-bookworm@sha256:…`, `MEETCODE_CPP_BASE=gcc:14.3.0-bookworm@sha256:…`, and `MEETCODE_JAVA_BASE=eclipse-temurin:21-jdk-jammy@sha256:…`. Run `scripts/build-phase05-runners.sh` on the dedicated host with `MEETCODE_ISOLATED_JUDGE=yes` and the explicit dedicated `EVALUATION_DOCKER_HOST=unix:///path/to/judge.sock`. The script prints the content-addressed IDs for the worker. Record your daemon version, architecture, base digests and resulting IDs. The build uses the host's native architecture.
3. Set the Evaluation Service config using its `.env.example`. Use the locally provisioned distinct machine tokens and the exact fixed private API URLs. On a disposable isolated local test network, `EVALUATION_ALLOW_LOCAL_HTTP=true` permits HTTP. For a remote daemon configure `tcp://judge-host:2376` and an absolute `EVALUATION_DOCKER_CERT_PATH` with Docker client TLS files. Set `EVALUATION_ISOLATED_HOST=true`, the namespace and all three image IDs. Set `EVALUATION_ENABLED=true` only for this judge.
4. Start the private worker with `backend/evaluation-service/run-local.sh` or the JAR with equivalent injected configuration. Check `/actuator/health/readiness` on its private address and inspect its startup log. Readiness preflight runs a trusted probe in each image. Keep RabbitMQ's consumer acknowledgment timeout above the configured maximum job, bounded publication and cleanup time. The stock 30 minute broker timeout covers the supported maximum job of ten minutes plus those margins.

## Tests

Run these yourself from `backend` after setting Java 21.

```bash
./mvnw -B -ntp -pl evaluation-service -am test
./mvnw -B -ntp -Pintegration -pl evaluation-service -am verify
```

The integration profile starts an ephemeral Testcontainers RabbitMQ for broker tests. To include the real sandbox suite, point the `EVALUATION_*` Docker, namespace and image settings at the approved judge and explicitly set `MEETCODE_SANDBOX_IT=yes`. Stop any worker using the same namespace first. The isolated tests use controlled programs only.

For the existing API smoke, supply fresh local ADMIN and USER access tokens through `MEETCODE_SMOKE_ADMIN_TOKEN` and `MEETCODE_SMOKE_USER_TOKEN`, then run `MEETCODE_PHASE05_LOCAL_SMOKE=yes scripts/phase05-smoke.sh`. The script uses the loopback Gateway, creates one original problem with public and hidden cases, and polls real submissions in all three languages. The synthetic problem and submissions remain in the local data store. Verify the judge has no residual containers using the namespace label filter. Stop the worker, then use `scripts/dev-down.sh` for the app stack.

For the Blind 75 seed, use `EVALUATION_MAX_JOB_DURATION_MS=360000` and `EVALUATION_ORPHAN_GRACE_SECONDS=600`. The judge checks that its whole-job budget covers the number of cases times the pinned per-case limit, plus the compile budget for compiled languages. The catalog has up to 100 cases at up to 3000 ms each. Preserve the per-case limit and allow additional time in the whole-job budget for sandbox setup and artifact reads.

Investigate stalled attempts through broker queue depth and the private health/logs. Quarantine reason `TERMINAL_PUBLICATION_UNCONFIRMED` means canonical state must be checked before any manual redrive. The quarantine payload preserves validated request identifiers and a body digest. Fix missing bindings, broker connectivity or judge cleanup before restarting a paused worker.

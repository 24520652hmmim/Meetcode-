# Local setup and recovery

Provided commands are for later explicit use; agent did not run them in code-only mode.

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
./scripts/dev-up.sh
(cd backend && ./mvnw -Dmaven.test.skip=true package)
./scripts/run-service.sh problem-service
./scripts/run-service.sh submission-service
./scripts/run-service.sh api-gateway
```

Use separate terminals, plus User Service for authenticated tokens. Auth/Problem/Submission route flags defaultfalse until reviewed verification. Existing .env preserved by base initializer; later scripts only supply missing settings and refuse conflicting existing credentials. No real credential is committed or printed. backend/submission-service/.local/credentials/problem.token authenticates outbound Problem metadata; backend/evaluation-service/.local/credentials/submission.token is distinct inbound source access. Hash only on Submission side for the latter. Use trusted explicit mounts/injection outside local, not the local bootstrap scripts. Production metadata base must be HTTPS. Windows equivalents: python scripts/init-auth-env.py; python scripts/init-problem-machine-env.py; python scripts/init-submission-env.py; backend/mvnw.cmd; existing local-env.py wrapper for individual JARs. Harden Windows ACLs manually.

Provisioning declares topology and scoped users before runtime; RabbitAdmin auto-declaration disabled. Dedicated publisher/consumer principals: Submission writes submission.events and reads/configures own result queue; Evaluation writes evaluation.events and reads/configures own requested queue; Battle/Recommendation read/configure only their future graded queues and have no write exchange. Admin/bootstrap alone declares exchanges/bindings. Legacy Phase01 local app user remains vhost-scoped with broad rights for compatibility and is no longer passed to Java service processes; retire it explicitly only after checking legacy clients. No user in applications uses broker admin credentials. Reprovision never deletes/recreates queues; incompatible arguments fail for explicit migration. Do not purge future queues to solve configuration conflicts.

No consumer is registered in future Evaluation/Battle/Recommendation services; early jobs/grades accumulate durably. Monitor disk, queue depths and outbox gauges; no TTL or queue cap silently discards early events. Classic queue dead-letter republish is not an at-least-once DLX guarantee if DLX destinations/broker fail; Phase06 must improve retry/redrive/durability/capacity operations. Persistent messages/durable queues alone are not a replicated HA deployment.

Readiness uses DB only so broker outage does not disable durable acceptance. /actuator/health/delivery includes broker and outbox health; root health can be DOWN while readiness is UP. Liveness is process-only. Gateway readiness is independent of downstreams. New requests still need live Problem metadata; idempotent replay does not. Capacity rejects new requests at observed backlog10000 or oldestage3600s. Source and whole-body caps plus bounded Tomcat upload timeout protect ingestion but are not a global edge throttle.

Metrics in the in-process registry: acceptance response outcomes (including replays; not a unique-submission counter), HTTP server request latency, outbox pending/failed/oldest age/publish latency/outcomes, result outcomes, consumer invalid/retry/rejected/error. No user IDs, source or tokens as tags. Management exposes health only; attach a private metrics exporter separately if needed. No alert notifications or public metrics endpoint is claimed. Disabled relay is reported unhealthy in delivery group; relay defaults on outside tests.

Private maintenance after fixing broker/topology (authorized operator SQL only, inspect before changing):

```sql
SELECT event_id, aggregate_id, event_type, status, attempt_count, last_error
FROM app.outbox_events WHERE status='FAILED' ORDER BY created_at LIMIT 100;
-- Requeue only explicitly reviewed IDs, retain original payload and event ID.
UPDATE app.outbox_events
SET status='NEW',attempt_count=0,next_attempt_at=clock_timestamp(),
    lease_owner=NULL,lease_until=NULL,lease_token=NULL,last_error=NULL
WHERE event_id='<reviewed-event-uuid>'::uuid AND status='FAILED';
```

No public redrive API, unpublished purge or automatic rejudge. Replay DLQ only after classifying schema/conflict/stale failures; conflicting canonical results must never overwrite the first result. Keep original event/attempt identity. Investigate persistent leases/FAILED/dead-letter counts using private operations; never log payload/source. Do not stop shared infra, delete volumes or run destructive failure tests outside disposable containers.

For an ADMIN account, first register normally, then an explicitly authorized operator may grant the seeded ADMIN role in User database with bound existing user UUID; re-login/refresh to obtain the role. No default administrator/password or public provisioning endpoint is added. Problem publish before new submissions uses Phase03 authoring and machine contracts; no direct Mongo/MinIO access from Submission.

Later verification commands: (cd backend && ./mvnw clean verify); (cd backend && ./mvnw -Pintegration verify). SubmissionPipelineIT uses disposable PostgreSQL/Rabbit and a mock metadata client; a separate HTTP client contract fixture checks the typed metadata wire contract. TestEvaluator is test-only, deterministic and never executes source. Actual real-Problem/Gateway multi-process end-to-end, scoped broker ACLs, crash/kill and every outage/race acceptance criterion remain to be run. No source test being present is a passing result.

Current env layout: each application owns backend/<module>/.env; infrastructure owns infrastructure/.env. Use scripts/compose.py for all Compose operations. See [environment ownership](../ENVIRONMENT_LAYOUT.md). Earlier root-env wording is superseded by this layout.

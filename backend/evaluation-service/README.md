# MeetCode Evaluation Service

Evaluation consumes Submission's asynchronous judge requests and posts confirmed outcomes back to Submission. The worker is disabled by default. The Maven reactor retains Java 21 and its existing Spring Boot version.

Use the [Phase 05 runbook](../../docs/phase-05/RUNBOOK.md) to package, configure and start the worker on a private, dedicated judge. The local launcher loads only this module's `.env`. Management listens on port 8084 by default. See the [architecture](../../docs/phase-05/ARCHITECTURE.md) for wire behavior, limits and verdicts.

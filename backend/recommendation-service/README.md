# MeetCode recommendation-service

This application owns `pom.xml`, `.env.example`, ignored `.env`, `.gitignore`, profile configuration and `run-local.sh`. Its launcher reads only `backend/recommendation-service/.env`; no root/other-service env is read.

Initialize independent local files using the project-level scripts, then package this service and its library dependencies. Start from this directory:

```bash
./run-local.sh
```

Or from the project root: `./scripts/run-service.sh recommendation-service`. See the [Phase 13 setup, API and rollout guide](../../docs/phase-13/RECOMMENDATIONS.md) for local flags, Gemini configuration, grading replay and runtime verification. The [environment layout](../../docs/ENVIRONMENT_LAYOUT.md) describes the service-owned files and infrastructure credentials.

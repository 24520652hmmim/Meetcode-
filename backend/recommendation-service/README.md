# MeetCode recommendation-service

This application owns `pom.xml`, `.env.example`, ignored `.env`, `.gitignore`, profile configuration and `run-local.sh`. Its launcher reads only `backend/recommendation-service/.env`; no root/other-service env is read.

Initialize independent local files using the project-level scripts, then package this service and its library dependencies. Start from this directory:

```bash
./run-local.sh
```

Or from project root: `./scripts/run-service.sh recommendation-service`. Shared Maven parent manages versions/build only; runtime remains independent. Private values must never be committed. See [environment layout](../../docs/ENVIRONMENT_LAYOUT.md) for infrastructure provisioning, per-service credentials and migration of an old aggregate env. No runtime verification is claimed.

# Local setup (current independent env layout)

See [ENVIRONMENT_LAYOUT.md](../ENVIRONMENT_LAYOUT.md) for the current file ownership, credential lifecycle and optional migration of an old aggregate env. The root env layout in earlier implementation reports is historical.

Prerequisites: Java21, Python3.9+, Docker Composev2, openssl for explicit local key setup. Maven Wrapper remains under backend; each service has its own POM. No startup or verification was executed for the configuration split.

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
./scripts/dev-up.sh
(cd backend && ./mvnw -Dmaven.test.skip=true package)
./scripts/run-service.sh user-service
```

Other services run via their own wrapper/terminal, or `backend/<module>/run-local.sh`. Each application reads only its own `.env`. Infrastructure admin env lives at infrastructure/.env. Individual DB/app credentials remain in the owning service env; the explicit Compose provisioning helper collects only necessary account fields without creating a merged env file. Source files never source/evaluate env as shell code.

Use project-root `python3 scripts/compose.py ps -a`, `python3 scripts/compose.py logs --tail=80 postgres`, or `python3 scripts/compose.py config --quiet`. To inspect migration metadata, use compose.py exec postgres with a local administrator shell/psql and query migration.databasechangelog; do not print credentials or use runtime credentials for metadata access. Stable project name meetcode and all volume identities are unchanged. Down preserves volumes. Port changes must be reflected in each affected service's own endpoint configuration; do not kill unrelated processes.

Local profiles apply migrations with each owner's dedicated migrator credentials; production strips them from the launcher and disables automatic migrations by profile. Never modify applied changesets. Runtime-only startup uses the owning env configured for production and runtime credentials, behind protected ingress; do not reuse local secret values in deployment. Explicit migration startup can select local,migrate for the owning service; use an ephemeral management port and stop it after authorized migration. No standalone migration job is claimed.

Optional verification after explicit authorization: backend/./mvnw clean verify; backend/./mvnw -Pintegration verify; scripts/phase01-smoke.sh and scripts/phase02-smoke.sh. Diagnostic launchers read non-secret ports/flags/origin only, not admin or token values. Gateway product-route gates defaultoff pending security verification. Current API phases may supersede older smoke assumptions; inspect relevant phase docs before running them. Never exercise outages against shared data or delete volumes.

Windows: `python scripts/init-local-env.py`, the corresponding auth/machine initializers, `python scripts/compose.py ...`, `backend\mvnw.cmd`, and `python scripts/local-env.py <module> java -jar ...`. Harden env/key ACLs manually. No native Windows credential permission guarantee is claimed.

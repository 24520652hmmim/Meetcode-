# Independent microservice configuration

The old root .env.example is removed. Every executable application owns its own env template, ignored local env, gitignore, POM and local startup entry point. Technical library modules common/security-jwt/security-mvc have POM/gitignore but no runtime env.

```text
MeetCode/
  infrastructure/
    .env.example
    .env                 # ignored; infra admin/bootstrap settings only
    .gitignore
    docker-compose.yml
  backend/
    pom.xml              # Maven version/build management, no runtime configuration
    user-service/
      pom.xml
      .env.example
      .env               # ignored; only User settings and User credentials
      .gitignore
      run-local.sh
      .local/keys/       # ignored; private signer belongs to User
    problem-service/     # same env/POM/gitignore/startup layout
    submission-service/
    evaluation-service/
    battle-service/
    recommendation-service/
    api-gateway/
```

## Initialize local config

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
```

The first command creates eight independent .env files with mode0600, generates missing passwords for new files and preserves existing files. Runtime DB/migrator/broker/Mongo/MinIO credentials live in their owning service's env, not infrastructure env. Shared Redis connection values/password are copied into the three owning app env files during initial provisioning; Redis remains one local password-protected instance, not service ACL isolation. Changing an existing password is an explicit coordinated rotation, never an initializer side effect.

No application reads the root .env or another service's env. The launcher parses KEY=value as data, rejects keys absent from that service's template and does not inherit unrelated shell secrets. No shell source/eval/interpolation of env contents. Public-key file paths are resolved relative to project root; files may be absolute for trusted external mounts. Production launch removes local migrator credentials, including when production appears in a comma-separated profile list. This local launcher is not a production secret manager.

New env templates contain non-secret defaults and empty passwords/token fields. Run the initializer instead of copying templates and expecting empty secrets to work. Existing partially configured env files are preserved and must be repaired explicitly using the owning template. Values are unquoted data-only strings; embedded newlines/NUL and duplicate keys are rejected. Do not print configuration files in diagnostics.

## Start one app independently

After packaging separately with Java21/Maven:

```bash
./scripts/run-service.sh user-service
# Equivalent module-owned entry point:
cd backend/user-service
./run-local.sh
```

Both commands read backend/user-service/.env only. A direct manual equivalent from project root is `python3 scripts/local-env.py user-service java -jar backend/user-service/target/user-service-0.1.0-SNAPSHOT.jar`. Other modules use their own env/JAR. Each service retains application.yml/profile files. POM parent and technical libraries manage compilation; they do not merge environment settings. No Maven coordinate, DB name, issuer, volume name or API contract was renamed.

Change a service port in its own env and update the corresponding upstream URL in Gateway env; update Submission's own Problem base URL if Problem moves. Change infrastructure port in infrastructure env and explicitly align affected app env endpoints. Gateway route gates and CORS origins belong to Gateway env; User's auth-origin allowlist belongs to User env. Coordinate trusted issuer/audience/key ID and origins between applications rather than reading a shared config file at runtime.

## Infrastructure provisioning

```bash
./scripts/dev-up.sh
python3 scripts/compose.py ps -a
python3 scripts/compose.py config --quiet
./scripts/reprovision.sh
./scripts/dev-down.sh
```

Only the explicit provisioning launcher reads multiple owned env files: infrastructure admin values plus an allowlist of DB/Mongo/MinIO/broker account fields needed to create accounts. It passes those to the Compose process without writing an aggregate env file. It does not pass JWT keys, auth tokens or app feature flags. Actual containers still receive only variables explicitly mapped in their Compose environment blocks. Individual app launchers never use this orchestration path. Stable --project-name meetcode/network/volumes are retained. Down never removes volumes.

Use compose.py for all Compose commands; passing infrastructure/.env directly to docker compose is insufficient for jobs that need service-owned provisioning inputs. Do not replace the helper with a shared credentials file. Missing env configuration fails with a file path, not a dump of credentials.

## Key and machine-token ownership

- User owns backend/user-service/.local/keys/access-private.pem and its own public key. Validators each own a separate public-key copy under their module's .local/keys. No validator env accepts a private-key variable.
- Raw Problem caller credentials live under the caller's .local/credentials/problem.token. Problem env stores only their configured SHA-256 hashes. Submission additionally holds its outbound credential in its own env because that client consumes an environment setting.
- Raw Submission execution credential belongs to Evaluation at backend/evaluation-service/.local/credentials/submission.token. Submission env stores its hash only.
- Legacy .local/keys and .local/callers files, when present, are reused/copied by explicit initializers without overwriting current keys or rotating identities. Keep legacy backups private; the scripts never delete them automatically.

No real keys/tokens/env files were generated in this refactor. These commands are implementation entry points, not evidence they were executed.

## Migrate an existing aggregate env

No active .env existed in the inspected checkout. For an older installation that has one:

```bash
python3 scripts/split-legacy-env.py
```

This preflights conflicts/unmapped custom keys, preserves existing values including signing paths/issuer/database IDs, creates owned env files without overwriting existing files, keeps original bytes under ignored .local/env-backups with mode0600, then removes the active root aggregate file. It never changes database contents, keys or token values. Run init-local-env.sh afterwards to initialize any newly absent files, then the explicit key/machine initializers as needed. If a migrated existing file has blank required passwords because the old configuration was incomplete, supply credentials explicitly; do not silently regenerate credentials for persisted volumes. No rollback is automatic: use the restricted backup and coordinate restoration explicitly.

## Windows

```powershell
python scripts/init-local-env.py
python scripts/init-auth-env.py
python scripts/init-problem-machine-env.py
python scripts/init-submission-env.py
python scripts/compose.py up -d --wait postgres mongodb redis rabbitmq minio
python scripts/local-env.py user-service java -jar backend/user-service/target/user-service-0.1.0-SNAPSHOT.jar
```

Apply restrictive Windows file ACLs yourself; POSIX mode0600 is not an ACL guarantee. Bash wrappers remain macOS/Linux/WSL-compatible. No build, app startup, key/token provisioning, Docker operation or tests were executed for this refactor.

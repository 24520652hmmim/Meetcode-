#!/usr/bin/env python3
"""Explicit non-rotating migration from an old root env to owned env files."""
import os
from datetime import datetime, timezone
from env_tools import ROOT, SERVICES, create, folder, read, template

legacy_path = ROOT / ".env"
if not legacy_path.exists():
    raise SystemExit("No legacy root .env to migrate")
legacy = read(legacy_path)
plans = []
used = set()
for scope in ("infra", *SERVICES):
    defaults = template(scope)
    values = {key: legacy.get(key, default) for key, default in defaults.items()}
    used.update(set(defaults) & set(legacy))
    destination = folder(scope) / ".env"
    if destination.exists():
        current = read(destination)
        if any(key in legacy and current.get(key) != legacy[key] for key in defaults):
            raise SystemExit("Existing scoped env conflicts with legacy config in " + scope + "; nothing overwritten")
    else:
        plans.append((destination, values))
if set(legacy) - used:
    raise SystemExit("Legacy env has unmapped custom keys; map them explicitly before migration (no values printed)")
for destination, values in plans:
    create(destination, values)
backup = ROOT / ".local" / "env-backups"
backup.mkdir(parents=True, exist_ok=True, mode=0o700)
name = "root-env-" + datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ") + ".backup"
# Preserve original bytes in a restricted backup before removing the active aggregate file.
fd = os.open(backup / name, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(fd, "wb") as output:
    output.write(legacy_path.read_bytes())
legacy_path.unlink()
print("Legacy env split without rotating secrets. Original retained under .local/env-backups; no aggregate active env remains.")

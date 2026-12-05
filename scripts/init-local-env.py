#!/usr/bin/env python3
"""Initialize independent env files; coordinate local bootstrap values once, not at app startup."""
import secrets
from env_tools import ROOT, SERVICES, create, folder, load, read, template

if (ROOT / ".env").exists():
    raise SystemExit("Legacy root .env detected. Run python3 scripts/split-legacy-env.py first; it preserves existing identities/secrets")
infra_path = folder("infra") / ".env"
if not infra_path.exists():
    values = template("infra")
    for key, value in values.items():
        if not value and key.endswith("_PASSWORD"):
            values[key] = secrets.token_hex(24)
    create(infra_path, values)
infra = load("infra")
for module in SERVICES:
    destination = folder(module) / ".env"
    if destination.exists():
        continue
    values = template(module)
    for key, value in values.items():
        if key in infra:
            values[key] = infra[key]
        elif not value and (key.endswith("_PASSWORD") or key.endswith("_SECRET_KEY")):
            values[key] = secrets.token_hex(24)
    create(destination, values)
print("Independent infrastructure and service env files initialized; existing files preserved. No secrets printed.")

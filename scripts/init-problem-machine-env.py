#!/usr/bin/env python3
"""Problem stores caller hashes; each caller owns its own raw credential."""
import hashlib
from env_tools import ROOT, credential, folder, load, update

settings = load("problem-service")
for caller in ("submission", "evaluation", "recommendation"):
    destination = folder(caller + "-service") / ".local/credentials/problem.token"
    legacy = ROOT / ".local/callers" / (caller + ".token")
    name = "PROBLEM_INTERNAL_" + caller.upper() + "_TOKEN_HASH"
    if settings.get(name) and not destination.exists() and not legacy.exists():
        raise SystemExit("Configured Problem hash lacks a matching caller credential; provision explicitly")
    raw = credential(destination, legacy)
    digest = hashlib.sha256(raw.encode()).hexdigest()
    update("problem-service", {name: digest})
    if caller == "submission":
        update("submission-service", {"SUBMISSION_PROBLEM_SERVICE_TOKEN": raw})
print("Problem caller hashes and caller-owned secrets configured. No raw credentials printed.")

#!/usr/bin/env python3
"""Submission owns its outbound token and inbound hash; Evaluation owns its raw execution token."""
import hashlib
from env_tools import ROOT, credential, folder, load, update

settings = load("submission-service")
problem = folder("submission-service") / ".local/credentials/problem.token"
if not problem.exists():
    raise SystemExit("Run init-problem-machine-env.sh first")
update("submission-service", {"SUBMISSION_PROBLEM_SERVICE_TOKEN": problem.read_text().strip()})
execution = folder("evaluation-service") / ".local/credentials/submission.token"
legacy = ROOT / ".local/callers/submission-evaluation.token"
if settings.get("SUBMISSION_EVALUATION_TOKEN_HASH") and not execution.exists() and not legacy.exists():
    raise SystemExit("Configured execution hash lacks its caller secret; provision explicitly")
raw = credential(execution, legacy)
update("submission-service", {"SUBMISSION_EVALUATION_TOKEN_HASH": hashlib.sha256(raw.encode()).hexdigest()})
print("Submission/Evaluation owned credentials preserved/provisioned. No tokens printed.")

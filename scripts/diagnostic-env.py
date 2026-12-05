#!/usr/bin/env python3
"""Exec explicit smoke scripts with non-secret port/route/origin config only."""
import os
import sys
from env_tools import ROOT, SERVICES, clean_environment, load

allowed = {"SPRING_PROFILES_ACTIVE", "AUTH_ALLOWED_ORIGINS", "AUTH_USER_ROUTES_ENABLED", "PROBLEM_ROUTES_ENABLED", "SUBMISSION_ROUTES_ENABLED"}
values = {}
for module in SERVICES:
    owned = load(module)
    for key, value in owned.items():
        if key.endswith("_PORT") and key in {"GATEWAY_PORT", "USER_PORT", "PROBLEM_PORT", "SUBMISSION_PORT", "EVALUATION_PORT", "BATTLE_PORT", "RECOMMENDATION_PORT"}:
            values[key] = value
        if module == "api-gateway" and key in allowed:
            values[key] = value
if len(sys.argv) != 2 or sys.argv[1] not in {"phase01-smoke.py", "phase02-smoke.py"}:
    raise SystemExit("Unknown diagnostic script")
environment = clean_environment()
environment.update(values)
os.execve(sys.executable, [sys.executable, str(ROOT / "scripts" / sys.argv[1])], environment)

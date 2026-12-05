#!/usr/bin/env python3
"""Exec one application using only its own env file; never load another service's secrets."""
import os
import sys
from urllib.parse import quote
from env_tools import SERVICES, clean_environment, load, rooted

if len(sys.argv) < 3 or sys.argv[1] not in (*SERVICES, "infra"):
    raise SystemExit("Usage: local-env.py <service-module|infra> <command> [args...]")
scope = sys.argv[1]
values = load(scope)
if scope == "problem-service":
    if not values.get("PROBLEM_MONGO_URI"):
        values["PROBLEM_MONGO_URI"] = (
            "mongodb://" + quote(values["PROBLEM_MONGO_USER"], safe="") + ":"
            + quote(values["PROBLEM_MONGO_PASSWORD"], safe="") + "@"
            + values["MONGO_HOST"] + ":" + values["MONGO_PORT"] + "/"
            + quote(values["PROBLEM_MONGO_DB"], safe="") + "?authSource="
            + quote(values["PROBLEM_MONGO_DB"], safe="")
            + "&connectTimeoutMS=2000&socketTimeoutMS=3000&serverSelectionTimeoutMS=3000"
        )
for key in ("AUTH_JWT_PUBLIC_KEY_FILE", "AUTH_JWT_PRIVATE_KEY_FILE"):
    if values.get(key):
        values[key] = str(rooted(values[key]))
if "production" in {profile.strip() for profile in values.get("SPRING_PROFILES_ACTIVE", "").split(",")}:
    values = {key: value for key, value in values.items() if "_MIGRATOR_" not in key}
environment = clean_environment()
environment.update(values)
os.execvpe(sys.argv[2], sys.argv[2:], environment)

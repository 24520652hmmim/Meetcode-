#!/usr/bin/env python3
"""Compose orchestration: infra admin config + explicitly scoped provisioning inputs, no aggregate env file."""
import os
import sys
from env_tools import ROOT, clean_environment, load

values = load("infra")
for service in ("user", "submission", "battle", "recommendation"):
    owned = load(service + "-service")
    for key, value in owned.items():
        if key.startswith(service.upper() + "_DB_") or key in ("RABBITMQ_" + service.upper() + "_USER", "RABBITMQ_" + service.upper() + "_PASSWORD"):
            values[key] = value
problem = load("problem-service")
for key in ("PROBLEM_MONGO_DB", "PROBLEM_MONGO_USER", "PROBLEM_MONGO_PASSWORD", "PROBLEM_S3_ACCESS_KEY", "PROBLEM_S3_SECRET_KEY", "PROBLEM_S3_BUCKET"):
    values[key] = problem[key]
evaluation = load("evaluation-service")
for key in ("RABBITMQ_EVALUATION_USER", "RABBITMQ_EVALUATION_PASSWORD"):
    values[key] = evaluation[key]
environment = clean_environment(docker=True)
environment.update(values)
command = ["docker", "compose", "--project-name", "meetcode", "--env-file", str(ROOT / "infrastructure" / ".env"), "-f", str(ROOT / "infrastructure" / "docker-compose.yml"), *sys.argv[1:]]
os.execvpe(command[0], command, environment)

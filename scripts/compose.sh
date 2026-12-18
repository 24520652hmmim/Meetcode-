#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

load_env infra
infra=("${entries[@]}")
for service in user submission battle recommendation; do
    load_env "$service-service"
    prefix=$(printf '%s' "$service" | tr '[:lower:]' '[:upper:]')
    for entry in "${entries[@]}"; do
        case "${entry%%=*}" in
            "${prefix}_DB_"*|"RABBITMQ_${prefix}_USER"|"RABBITMQ_${prefix}_PASSWORD") infra+=("$entry") ;;
        esac
    done
done
load_env problem-service
for key in PROBLEM_MONGO_DB PROBLEM_MONGO_USER PROBLEM_MONGO_PASSWORD PROBLEM_S3_ACCESS_KEY PROBLEM_S3_SECRET_KEY PROBLEM_S3_BUCKET; do
    value=$(env_get "$key")
    infra+=("$key=$value")
done
load_env evaluation-service
for key in RABBITMQ_EVALUATION_USER RABBITMQ_EVALUATION_PASSWORD; do
    value=$(env_get "$key")
    infra+=("$key=$value")
done
entries=("${infra[@]}")
clean_exec docker docker compose --project-name meetcode --env-file "$ROOT/infrastructure/.env" -f "$ROOT/infrastructure/docker-compose.yml" "$@"

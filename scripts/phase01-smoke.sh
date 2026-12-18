#!/usr/bin/env bash
set -eo pipefail
if [[ ${1:-} != --configured ]]; then
    exec "$(dirname "${BASH_SOURCE[0]}")/diagnostic-env.sh" phase01
fi
source "$(dirname "${BASH_SOURCE[0]}")/smoke-http.sh"

names=(gateway user problem submission evaluation battle recommendation)
ports=("${GATEWAY_PORT:-8080}" "${USER_PORT:-8081}" "${PROBLEM_PORT:-8082}" "${SUBMISSION_PORT:-8083}"
    "${EVALUATION_PORT:-8084}" "${BATTLE_PORT:-8085}" "${RECOMMENDATION_PORT:-8086}")
for port in "${ports[@]}"; do smoke_port "$port"; done
gateway="http://127.0.0.1:${ports[0]}"
for index in "${!names[@]}"; do
    service=${names[index]}
    base="http://127.0.0.1:${ports[index]}"
    for group in liveness readiness; do
        deadline=$((SECONDS + 45))
        until smoke_request GET "$base/actuator/health/$group" 200 2>/dev/null &&
              jq -e '.status == "UP"' "$response" >/dev/null 2>&1; do
            (( SECONDS < deadline )) || die "FAIL $service $group"
            sleep 1
        done
        printf 'PASS %s %s\n' "$service" "$group"
    done
    case "$service" in
        gateway|evaluation) continue ;;
    esac
    path="/api/v1/system/$service/ping"
    smoke_request GET "$gateway$path" 200
    request_id=$(smoke_header X-Request-ID)
    jq -e --arg service "$service-service" --arg id "$request_id" \
        '.data.service == $service and .requestId == $id and ($id | length == 36)' "$response" >/dev/null ||
        die "FAIL envelope $service"
    smoke_request GET "$base/v3/api-docs" 200
    jq -e --arg path "$path" 'has("openapi") and (.paths | has($path))' "$response" >/dev/null ||
        die "FAIL OpenAPI $service"
    smoke_request GET "$base/swagger-ui/index.html" 200
    printf 'PASS %s gateway ping and docs\n' "$service"
done
for path in /internal/secret /api/v1/users/me /api/v1/problems /api/v1/system/evaluation/ping \
        /v3/api-docs /actuator/env /actuator/health/downstream; do
    smoke_request GET "$gateway$path" 401,403,404
done
echo 'PASS gateway denied paths'

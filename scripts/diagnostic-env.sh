#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

case "${1:-}" in
    phase01|phase02) ;;
    *) die 'Unknown diagnostic script' ;;
esac
diagnostics=()
for module in "${services[@]}"; do
    load_env "$module"
    for entry in "${entries[@]}"; do
        case "${entry%%=*}" in
            GATEWAY_PORT|USER_PORT|PROBLEM_PORT|SUBMISSION_PORT|EVALUATION_PORT|BATTLE_PORT|RECOMMENDATION_PORT)
                diagnostics+=("$entry") ;;
            SPRING_PROFILES_ACTIVE|AUTH_ALLOWED_ORIGINS|AUTH_USER_ROUTES_ENABLED|PROBLEM_ROUTES_ENABLED|SUBMISSION_ROUTES_ENABLED)
                if [[ $module == api-gateway ]]; then diagnostics+=("$entry"); fi ;;
        esac
    done
done
entries=("${diagnostics[@]}")
clean_exec app bash "$ROOT/scripts/$1-smoke.sh" --configured

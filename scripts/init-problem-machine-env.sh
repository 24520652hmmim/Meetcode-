#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

load_env problem-service
for caller in submission evaluation recommendation; do
    path="$(scope_dir "$caller-service")/.local/credentials/problem.token"
    legacy="$ROOT/.local/callers/$caller.token"
    prefix=$(printf '%s' "$caller" | tr '[:lower:]' '[:upper:]')
    key="PROBLEM_INTERNAL_${prefix}_TOKEN_HASH"
    if [[ -n $(env_get "$key" || :) && ! -e $path && ! -e $legacy ]]; then
        die 'Configured Problem hash lacks a matching caller credential; provision explicitly'
    fi
    raw=$(credential "$path" "$legacy")
    digest=$(printf '%s' "$raw" | sha256)
    update_env problem-service "$key" "$digest"
    case "$caller" in
        submission|evaluation|recommendation) update_env "$caller-service" "${prefix}_PROBLEM_SERVICE_TOKEN" "$raw" ;;
    esac
done
echo 'Problem caller hashes and caller-owned secrets configured. No raw credentials printed.'

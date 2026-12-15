#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

for caller in battle submission; do
    case "$caller" in
        battle) receiver=submission; caller_key=BATTLE_SUBMISSION_CALLER_TOKEN; receiver_key=SUBMISSION_BATTLE_CALLER_TOKEN_HASH ;;
        submission) receiver=battle; caller_key=SUBMISSION_BATTLE_CALLER_TOKEN; receiver_key=BATTLE_SUBMISSION_CALLER_TOKEN_HASH ;;
    esac
    path="$(scope_dir "$caller-service")/.local/credentials/$receiver.token"
    load_env "$receiver-service"
    if [[ -n $(env_get "$receiver_key" || :) && ! -f $path ]]; then
        die "Configured $receiver credential hash lacks its caller secret; provision explicitly"
    fi
    raw=$(credential "$path" "")
    digest=$(printf '%s' "$raw" | sha256)
    update_env "$receiver-service" "$receiver_key" "$digest"
    update_env "$caller-service" "$caller_key" "$raw"
done
echo 'Battle and Submission machine credentials are configured.'

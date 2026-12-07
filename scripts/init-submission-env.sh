#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

load_env submission-service
problem="$(scope_dir submission-service)/.local/credentials/problem.token"
[[ -f $problem ]] || die 'Run init-problem-machine-env.sh first'
raw=$(cat -- "$problem")
[[ $raw =~ ^[a-zA-Z0-9_-]{43}$ ]] || die 'Invalid Submission-to-Problem credential'
update_env submission-service SUBMISSION_PROBLEM_SERVICE_TOKEN "$raw"
execution="$(scope_dir evaluation-service)/.local/credentials/submission.token"
legacy="$ROOT/.local/callers/submission-evaluation.token"
if [[ -n $(env_get SUBMISSION_EVALUATION_TOKEN_HASH || :) && ! -e $execution && ! -e $legacy ]]; then
    die 'Configured execution hash lacks its caller secret; provision explicitly'
fi
raw=$(credential "$execution" "$legacy")
digest=$(printf '%s' "$raw" | sha256)
update_env submission-service SUBMISSION_EVALUATION_TOKEN_HASH "$digest"
update_env evaluation-service EVALUATION_SUBMISSION_SERVICE_TOKEN "$raw"
echo 'Submission/Evaluation owned credentials preserved/provisioned. No tokens printed.'

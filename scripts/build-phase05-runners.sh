#!/usr/bin/env bash
set -euo pipefail
: "${MEETCODE_ISOLATED_JUDGE:?Set to yes on the dedicated Linux judge}"
[[ "$MEETCODE_ISOLATED_JUDGE" == yes && "$(uname -s)" == Linux ]]
: "${EVALUATION_DOCKER_HOST:?Set the dedicated local Docker socket URL}"
[[ "$EVALUATION_DOCKER_HOST" == unix:///*.sock ]]
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
for language in PYTHON CPP JAVA; do
    key="MEETCODE_${language}_BASE"
    base="${!key}"
    case "$language" in
        PYTHON) pattern='^python:3[.]12-slim-bookworm@sha256:[0-9a-f]{64}$' ;;
        CPP) pattern='^gcc:14[.]3[.]0-bookworm@sha256:[0-9a-f]{64}$' ;;
        JAVA) pattern='^eclipse-temurin:21-jdk-jammy@sha256:[0-9a-f]{64}$' ;;
    esac
    if [[ ! "$base" =~ $pattern ]]; then
        echo "Set $key to the approved base tag and digest" >&2
        exit 1
    fi
    dir="$(printf '%s' "$language" | tr '[:upper:]' '[:lower:]')"
    image="meetcode-runner-$dir:phase05"
    docker --host "$EVALUATION_DOCKER_HOST" build --pull --build-arg "BASE_IMAGE=$base" \
        --file "$root/infrastructure/sandbox/$dir/Dockerfile" --tag "$image" "$root/infrastructure/sandbox"
    id="$(docker --host "$EVALUATION_DOCKER_HOST" image inspect --format '{{.Id}}' "$image")"
    printf 'EVALUATION_%s_IMAGE=%s\n' "$language" "$id"
done

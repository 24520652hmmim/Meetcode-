#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

(( $# >= 2 )) || die 'Usage: local-env.sh <service-module|infra> <command> [args...]'
scope=$1
shift
load_env "$scope"
if [[ $scope == problem-service ]] && [[ -z $(env_get PROBLEM_MONGO_URI || :) ]]; then
    mongo_user=$(env_get PROBLEM_MONGO_USER | uri_encode)
    mongo_password=$(env_get PROBLEM_MONGO_PASSWORD | uri_encode)
    mongo_db=$(env_get PROBLEM_MONGO_DB | uri_encode)
    mongo_host=$(env_get MONGO_HOST)
    mongo_port=$(env_get MONGO_PORT)
    env_set PROBLEM_MONGO_URI "mongodb://$mongo_user:$mongo_password@$mongo_host:$mongo_port/$mongo_db?authSource=$mongo_db&connectTimeoutMS=2000&socketTimeoutMS=3000&serverSelectionTimeoutMS=3000"
fi
for key in AUTH_JWT_PUBLIC_KEY_FILE AUTH_JWT_PRIVATE_KEY_FILE; do
    value=$(env_get "$key") || continue
    if [[ -n $value ]]; then env_set "$key" "$(rooted "$value")"; fi
done
profiles=$(env_get SPRING_PROFILES_ACTIVE || :)
if [[ $profiles =~ (^|,)[[:space:]]*production[[:space:]]*(,|$) ]]; then
    for index in "${!entries[@]}"; do
        if [[ ${entries[index]%%=*} == *_MIGRATOR_* ]]; then unset 'entries[index]'; fi
    done
fi
clean_exec app "$@"

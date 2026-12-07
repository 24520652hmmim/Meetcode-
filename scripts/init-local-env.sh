#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"

[[ ! -e $ROOT/.env ]] || die "Legacy root .env detected. Run scripts/split-legacy-env.sh first"
infra_dir=$(scope_dir infra)
if [[ ! -e $infra_dir/.env ]]; then
    read_env "$infra_dir/.env.example"
    for entry in "${entries[@]}"; do
        key=${entry%%=*}
        if [[ $key == *_PASSWORD && -z ${entry#*=} ]]; then env_set "$key" "$(openssl rand -hex 24)"; fi
    done
    create_env "$infra_dir/.env"
fi

load_env infra
infra=("${entries[@]}")
for module in "${services[@]}"; do
    dir=$(scope_dir "$module")
    [[ ! -e $dir/.env ]] || continue
    read_env "$dir/.env.example"
    defaults=("${entries[@]}")
    entries=("${infra[@]}")
    for index in "${!defaults[@]}"; do
        key=${defaults[index]%%=*}
        if value=$(env_get "$key"); then
            defaults[index]="$key=$value"
        elif [[ ( $key == *_PASSWORD || $key == *_SECRET_KEY ) && -z ${defaults[index]#*=} ]]; then
            defaults[index]="$key=$(openssl rand -hex 24)"
        fi
    done
    entries=("${defaults[@]}")
    create_env "$dir/.env"
done
echo 'Independent infrastructure and service env files initialized; existing files preserved. No secrets printed.'

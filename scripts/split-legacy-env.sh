#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"
umask 077

legacy_path="$ROOT/.env"
[[ -f $legacy_path ]] || die 'No legacy root .env to migrate'
read_env "$legacy_path"
legacy=("${entries[@]}")
mapped=()
plans=()
for scope in infra "${services[@]}"; do
    dir=$(scope_dir "$scope")
    read_env "$dir/.env.example"
    keys=("${entries[@]%%=*}")
    mapped+=("${keys[@]}")
    if [[ -e $dir/.env ]]; then
        read_env "$dir/.env"
        for entry in "${legacy[@]}"; do
            key=${entry%%=*}
            contains_key "$key" "${keys[@]}" || continue
            if ! value=$(env_get "$key") || [[ $value != "${entry#*=}" ]]; then
                die "Existing scoped env conflicts with legacy config in $scope; nothing overwritten"
            fi
        done
    else
        plans+=("$scope")
    fi
done
for entry in "${legacy[@]}"; do
    contains_key "${entry%%=*}" "${mapped[@]}" || die 'Legacy env has unmapped custom keys; map them explicitly before migration'
done
for scope in "${plans[@]}"; do
    dir=$(scope_dir "$scope")
    read_env "$dir/.env.example"
    keys=("${entries[@]%%=*}")
    for entry in "${legacy[@]}"; do
        key=${entry%%=*}
        if contains_key "$key" "${keys[@]}"; then env_set "$key" "${entry#*=}"; fi
    done
    create_env "$dir/.env"
done
backup="$ROOT/.local/env-backups"
mkdir -p -- "$backup"
saved=$(mktemp "$backup/root-env-$(date -u +%Y%m%dT%H%M%SZ)-XXXXXXXX")
if ! cat -- "$legacy_path" > "$saved"; then
    rm -f -- "$saved"
    die 'Legacy env backup failed'
fi
mv -n -- "$saved" "$saved.backup"
[[ ! -e $saved ]] || die "Legacy env backup already exists"
rm -- "$legacy_path"
echo 'Legacy env split without rotating secrets. Original retained under .local/env-backups; no aggregate active env remains.'

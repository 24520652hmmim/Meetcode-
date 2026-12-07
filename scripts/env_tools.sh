#!/usr/bin/env bash
# Shared parser for data-only .env files. Never source those files.
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
services=(api-gateway user-service problem-service submission-service evaluation-service battle-service recommendation-service)
entries=()

die() { printf '%s\n' "$*" >&2; exit 1; }

scope_dir() {
    case "$1" in
        infra) printf '%s/infrastructure\n' "$ROOT" ;;
        api-gateway|user-service|problem-service|submission-service|evaluation-service|battle-service|recommendation-service)
            printf '%s/backend/%s\n' "$ROOT" "$1" ;;
        *) die "Unknown environment scope" ;;
    esac
}

read_env() {
    local path=$1 line key entry discarded
    entries=()
    [[ -f $path ]] || die "Missing ${path#"$ROOT/"}; run scripts/init-local-env.sh"
    if IFS= read -r -d '' discarded < "$path"; then
        die "Invalid data-only env format in ${path#"$ROOT/"}"
    fi
    while IFS= read -r line || [[ -n $line ]]; do
        line=${line%$'\r'}
        [[ -z $line || $line == \#* ]] && continue
        key=${line%%=*}
        [[ $line == *=* && $key =~ ^[A-Z][A-Z0-9_]*$ && $line != *$'\r'* ]] ||
            die "Invalid data-only env format in ${path#"$ROOT/"}"
        for entry in "${entries[@]}"; do
            [[ ${entry%%=*} != "$key" ]] || die "Duplicate environment key in ${path#"$ROOT/"}"
        done
        entries+=("$line")
    done < "$path"
}

env_get() {
    local key=$1 entry
    for entry in "${entries[@]}"; do
        if [[ ${entry%%=*} == "$key" ]]; then
            printf '%s' "${entry#*=}"
            return 0
        fi
    done
    return 1
}

env_set() {
    local key=$1 value=$2 index
    for index in "${!entries[@]}"; do
        if [[ ${entries[index]%%=*} == "$key" ]]; then
            entries[index]="$key=$value"
            return
        fi
    done
    entries+=("$key=$value")
}

load_env() {
    local dir entry key
    local -a allowed
    dir=$(scope_dir "$1")
    read_env "$dir/.env.example"
    allowed=("${entries[@]%%=*}")
    read_env "$dir/.env"
    for entry in "${entries[@]}"; do
        key=${entry%%=*}
        contains_key "$key" "${allowed[@]}" || die "Unexpected key in ${dir#"$ROOT/"}/.env; use that scope's template"
    done
}

contains_key() {
    local wanted=$1 candidate
    shift
    for candidate; do
        [[ $candidate != "$wanted" ]] || return 0
    done
    return 1
}

write_env() {
    printf '%s\n' '# Local configuration. Do not commit or share.'
    if (("${#entries[@]}" > 0)); then printf '%s\n' "${entries[@]}"; fi
}

create_env() {
    (umask 077; set -o noclobber; write_env > "$1")
}

update_env() (
    local scope=$1 key=$2 value=$3 dir current temporary
    dir=$(scope_dir "$scope")
    read_env "$dir/.env.example"
    env_get "$key" >/dev/null || die "Key does not belong to $scope"
    load_env "$scope"
    current=$(env_get "$key") || current=
    [[ -z $current || $current == "$value" ]] || die "Existing configuration differs in $scope; coordinate changes explicitly"
    env_set "$key" "$value"
    umask 077
    temporary=$(mktemp "$dir/.env.update-XXXXXXXX")
    trap 'rm -f -- "$temporary"' EXIT
    write_env > "$temporary"
    mv -f -- "$temporary" "$dir/.env"
)

rooted() {
    case "$1" in
        /*) printf '%s' "$1" ;;
        *) printf '%s/%s' "$ROOT" "$1" ;;
    esac
}

random_token() {
    openssl rand -base64 "$1" | tr '+/' '_-' | tr -d '=\n'
}

credential() (
    local path=$1 legacy=$2 value
    umask 077
    mkdir -p -- "${path%/*}"
    if [[ ! -e $path ]]; then
        if [[ -f $legacy ]]; then value=$(cat -- "$legacy"); else value=$(random_token 32); fi
        [[ $value =~ ^[a-zA-Z0-9_-]{43}$ ]] || die "Invalid legacy local caller credential"
        (set -o noclobber; printf '%s\n' "$value" > "$path")
    fi
    value=$(cat -- "$path")
    [[ $value =~ ^[a-zA-Z0-9_-]{43}$ ]] || die "Invalid existing local caller credential; refusing overwrite"
    printf '%s' "$value"
)

sha256() {
    openssl dgst -sha256 -r | cut -d ' ' -f 1
}

uri_encode() {
    jq -sRr @uri
}

clean_exec() {
    local mode=$1 name entry
    shift
    while IFS= read -r name; do
        case "$name" in
            PATH|JAVA_HOME|HOME|USER|TMPDIR|TMP|TEMP|LANG|LC_*|TZ|TERM|COLORTERM|SYSTEMROOT|SystemRoot|WINDIR|COMSPEC|PATHEXT|SSL_CERT_FILE|SSL_CERT_DIR) ;;
            DOCKER_HOST|DOCKER_CONTEXT|DOCKER_TLS_VERIFY|DOCKER_CERT_PATH|DOCKER_CONFIG)
                if [[ $mode != docker ]]; then export -n "$name"; fi ;;
            *) export -n "$name" ;;
        esac
    done < <(compgen -e)
    for entry in "${entries[@]}"; do export "$entry"; done
    exec "$@"
}

#!/usr/bin/env bash
# Shared curl adapter for loopback smoke scripts. Response bodies and headers stay private.
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"
umask 077
smoke_dir=$(mktemp -d "${TMPDIR:-/tmp}/meetcode-smoke.XXXXXXXX")
trap 'rm -rf -- "$smoke_dir"' EXIT
response="$smoke_dir/response"
response_headers="$smoke_dir/headers"
auth_header="$smoke_dir/authorization"

smoke_port() {
    [[ $1 =~ ^[0-9]{1,5}$ ]] || die "Invalid smoke HTTP port"
}

smoke_uuid() {
    uuidgen | tr '[:upper:]' '[:lower:]'
}

smoke_request() {
    local method=$1 url=$2 expected=$3 code
    shift 3
    code=$(curl --disable --silent --show-error --noproxy '*' --max-time 10 --max-filesize 1048576 \
        --request "$method" --header "X-Request-ID: $(smoke_uuid)" \
        --dump-header "$response_headers" --output "$response" --write-out '%{http_code}' "$@" "$url") ||
        return 1
    case ",$expected," in
        *",$code,"*) ;;
        *) printf 'Unexpected HTTP %s for %s %s\n' "$code" "$method" "$url" >&2; return 1 ;;
    esac
}

smoke_header() {
    awk -v wanted="$1" '
        index($0, ":") {
            key = substr($0, 1, index($0, ":") - 1)
            if (tolower(key) == tolower(wanted)) {
                value = substr($0, length(key) + 2)
                sub(/^[ \t]+/, "", value)
                sub(/\r$/, "", value)
                print value
            }
        }
    ' "$response_headers" | tail -n 1
}

smoke_auth() {
    local token=$1
    [[ $token =~ ^[a-zA-Z0-9._~-]+$ ]] || die 'Invalid smoke bearer token'
    printf 'Authorization: Bearer %s\n' "$token" > "$auth_header"
}

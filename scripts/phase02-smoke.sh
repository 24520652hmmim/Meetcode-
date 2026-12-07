#!/usr/bin/env bash
set -eo pipefail
if [[ ${1:-} != --configured ]]; then
    exec "$(dirname "${BASH_SOURCE[0]}")/diagnostic-env.sh" phase02
fi
source "$(dirname "${BASH_SOURCE[0]}")/smoke-http.sh"

[[ ${SPRING_PROFILES_ACTIVE:-} == local ]] || die 'Local profile required for this explicit smoke script'
case "${AUTH_USER_ROUTES_ENABLED:-false}" in
    [Tt][Rr][Uu][Ee]) ;;
    *) die 'Enable AUTH_USER_ROUTES_ENABLED for this smoke script' ;;
esac
smoke_port "${GATEWAY_PORT:-8080}"
smoke_port "${USER_PORT:-8081}"
gateway="http://127.0.0.1:${GATEWAY_PORT:-8080}"
user="http://127.0.0.1:${USER_PORT:-8081}"
origin=${AUTH_ALLOWED_ORIGINS%%,*}
cookie_jar="$smoke_dir/cookies"
body="$smoke_dir/body"
: > "$cookie_jar"

call() {
    local method=$1 url=$2 expected=$3 request_id
    shift 3
    smoke_request "$method" "$url" "$expected" --cookie "$cookie_jar" --cookie-jar "$cookie_jar" "$@"
    if [[ -s $response ]]; then
        request_id=$(smoke_header X-Request-ID)
        jq -e --arg id "$request_id" '.requestId == $id and ($id | length > 0)' "$response" >/dev/null ||
            die 'FAIL request ID consistency'
    fi
}

name="smoke_$(openssl rand -hex 6)"
password=$(random_token 24)
export name password
jq -nc '{username: env.name, email: (env.name + "@example.test"), password: env.password, displayName: "Synthetic smoke account"}' > "$body"
call POST "$gateway/api/v1/auth/register" 201 -H "Origin: $origin" -H 'Content-Type: application/json' --data-binary "@$body"
jq -e '.data.rating == 1200' "$response" >/dev/null || die 'FAIL initial rating'
jq -nc '{identifier: env.name, password: env.password}' > "$body"
unset password
call POST "$gateway/api/v1/auth/login" 200 -H "Origin: $origin" -H 'Content-Type: application/json' --data-binary "@$body"
[[ $(smoke_header Cache-Control) == no-store ]] || die 'FAIL auth cache policy'
smoke_auth "$(jq -er '.data.accessToken' "$response")"
call GET "$user/api/v1/users/me" 401
call GET "$gateway/api/v1/users/me" 200 -H "@$auth_header"
uid=$(jq -er '.data.id | select(test("^[0-9a-f-]{36}$"))' "$response")
call GET "$user/api/v1/users/me" 200 -H "@$auth_header"
jq -e --arg name "$name" '.data.username == $name' "$response" >/dev/null || die 'FAIL owner profile'
call GET "$gateway/api/v1/users/$uid" 200 -H "@$auth_header"
jq -e '.data | (has("email") or has("roles")) | not' "$response" >/dev/null || die 'FAIL public profile privacy'
call PATCH "$gateway/api/v1/users/me" 200 -H "Origin: $origin" -H "@$auth_header" \
    -H 'Content-Type: application/json' --data-binary '{"displayName":"Updated synthetic name"}'
call GET "$gateway/api/v1/users/me/rating-history" 200 -H "@$auth_header"
call POST "$gateway/api/v1/auth/refresh" 403
call POST "$gateway/api/v1/auth/refresh" 200 -H "Origin: $origin" -H 'Authorization: Bearer expired-or-invalid'
smoke_auth "$(jq -er '.data.accessToken' "$response")"
call POST "$gateway/api/v1/auth/logout" 204 -H "Origin: $origin" -H 'Authorization: Bearer expired-or-invalid'
call POST "$gateway/api/v1/auth/refresh" 401 -H "Origin: $origin"
call POST "$gateway/api/v1/auth/logout" 204 -H "Origin: $origin"
for path in /api/v1/users/me/submissions /api/v1/users/me/battles /api/v1/users/me/skills \
        /api/v1/users/me/recommendations /internal/users; do
    call GET "$gateway$path" 401,403,404 -H "@$auth_header"
done
echo 'PASS Gateway/User auth flow, direct-service validation, cookie logout and route ownership checks'
echo 'One synthetic account remains in the project-owned local DB; no volumes removed'

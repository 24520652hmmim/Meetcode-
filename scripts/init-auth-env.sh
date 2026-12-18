#!/usr/bin/env bash
set -eo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env_tools.sh"
umask 077

load_env user-service
private=$(env_get AUTH_JWT_PRIVATE_KEY_FILE)
public=$(env_get AUTH_JWT_PUBLIC_KEY_FILE)
[[ -n $private && -n $public ]] || die 'User signer key paths are required'
private=$(rooted "$private")
public=$(rooted "$public")
issuer=$(env_get AUTH_JWT_ISSUER)
audience=$(env_get AUTH_JWT_AUDIENCE)
key_id=$(env_get AUTH_JWT_KEY_ID)
mkdir -p -- "${private%/*}"
lock="${private%/*}/.generation-lock"
mkdir -- "$lock" 2>/dev/null || die 'Key setup already running; inspect the User-owned generation lock'
trap 'rm -f -- "$lock/private.pem" "$lock/public.pem"; rmdir -- "$lock"' EXIT

copy_key() (
    mkdir -p -- "${2%/*}"
    set -o noclobber
    cat -- "$1" > "$2"
)

check_pair() {
    if [[ ( -e $1 && ! -e $2 ) || ( ! -e $1 && -e $2 ) ]]; then die "$3"; fi
}

check_pair "$private" "$public" 'Incomplete User key pair; refusing overwrite'
if [[ ! -e $private ]]; then
    legacy="$ROOT/.local/keys"
    check_pair "$legacy/access-private.pem" "$legacy/access-public.pem" 'Incomplete legacy key pair; repair explicitly before migrating'
    if [[ -f $legacy/access-private.pem ]]; then
        copy_key "$legacy/access-private.pem" "$private"
        copy_key "$legacy/access-public.pem" "$public"
    else
        openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$lock/private.pem" 2>/dev/null ||
            die 'Local key generation failed'
        openssl pkey -in "$lock/private.pem" -pubout -out "$lock/public.pem" 2>/dev/null ||
            die 'Local public key generation failed'
        copy_key "$lock/private.pem" "$private"
        copy_key "$lock/public.pem" "$public"
    fi
fi

for module in "${services[@]}"; do
    [[ $module != user-service ]] || continue
    load_env "$module"
    if [[ $module == evaluation-service ]] && [[ $(env_get EVALUATION_PREVIEW_ENABLED || :) == true ]]; then
        update_env "$module" AUTH_JWT_ISSUER "$issuer"
        update_env "$module" AUTH_JWT_AUDIENCE "$audience"
        update_env "$module" AUTH_JWT_KEY_ID "$key_id"
        if [[ -z $(env_get AUTH_JWT_PUBLIC_KEY_FILE || :) ]]; then
            update_env "$module" AUTH_JWT_PUBLIC_KEY_FILE backend/evaluation-service/.local/keys/access-public.pem
        fi
        load_env "$module"
    elif [[ $module == evaluation-service ]]; then
        continue
    fi
    if [[ $(env_get AUTH_JWT_ISSUER) != "$issuer" || $(env_get AUTH_JWT_AUDIENCE) != "$audience" ||
          $(env_get AUTH_JWT_KEY_ID) != "$key_id" ]]; then
        die "Trust identity differs in $module; coordinate rotation explicitly"
    fi
    destination=$(env_get AUTH_JWT_PUBLIC_KEY_FILE)
    [[ -n $destination ]] || die "Public key path required in $module"
    destination=$(rooted "$destination")
    if [[ -e $destination ]]; then
        cmp -s "$public" "$destination" || die "Existing trusted public key differs in $module; refusing overwrite"
    else
        copy_key "$public" "$destination"
    fi
done
echo 'User signer and separate validator public-key copies preserved/provisioned. No key material printed.'

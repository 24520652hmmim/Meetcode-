#!/usr/bin/env python3
"""User owns its signer; each validator owns a separate trusted public-key copy."""
import os
import subprocess
import tempfile
from env_tools import ROOT, VALIDATORS, load, rooted

user = load("user-service")
private = rooted(user["AUTH_JWT_PRIVATE_KEY_FILE"])
public = rooted(user["AUTH_JWT_PUBLIC_KEY_FILE"])


def exclusive(path, value):
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "wb") as output:
        output.write(value)


private.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
lock = private.parent / ".generation-lock"
try:
    lock.mkdir(mode=0o700)
except FileExistsError:
    raise SystemExit("Key setup already running; inspect the User-owned generation lock")
try:
    if private.exists() != public.exists():
        raise SystemExit("Incomplete User key pair; refusing overwrite")
    if not private.exists():
        legacy_private = ROOT / ".local/keys/access-private.pem"
        legacy_public = ROOT / ".local/keys/access-public.pem"
        if legacy_private.exists() != legacy_public.exists():
            raise SystemExit("Incomplete legacy key pair; repair explicitly before migrating")
        if legacy_private.exists():
            exclusive(private, legacy_private.read_bytes())
            exclusive(public, legacy_public.read_bytes())
        else:
            with tempfile.TemporaryDirectory(dir=private.parent) as temporary:
                p = os.path.join(temporary, "private.pem")
                q = os.path.join(temporary, "public.pem")
                subprocess.run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072", "-out", p], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                subprocess.run(["openssl", "pkey", "-in", p, "-pubout", "-out", q], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                with open(p, "rb") as source:
                    exclusive(private, source.read())
                with open(q, "rb") as source:
                    exclusive(public, source.read())
    trusted = public.read_bytes()
    for module in VALIDATORS:
        if module == "user-service":
            continue
        settings = load(module)
        if any(settings[key] != user[key] for key in ("AUTH_JWT_ISSUER", "AUTH_JWT_AUDIENCE", "AUTH_JWT_KEY_ID")):
            raise SystemExit("Trust identity differs in " + module + "; coordinate rotation explicitly")
        destination = rooted(settings["AUTH_JWT_PUBLIC_KEY_FILE"])
        if destination.exists():
            if destination.read_bytes() != trusted:
                raise SystemExit("Existing trusted public key differs in " + module + "; refusing overwrite")
        else:
            exclusive(destination, trusted)
except (OSError, subprocess.CalledProcessError):
    raise SystemExit("Local key setup failed; existing keys were not overwritten")
finally:
    lock.rmdir()
print("User signer and separate validator public-key copies preserved/provisioned. No key material printed.")

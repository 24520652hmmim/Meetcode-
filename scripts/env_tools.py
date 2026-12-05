"""Data-only env files and service paths. Contains no shared runtime configuration or secrets."""
from pathlib import Path
import os
import re
import secrets
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SERVICES = (
    "api-gateway", "user-service", "problem-service", "submission-service",
    "evaluation-service", "battle-service", "recommendation-service",
)
VALIDATORS = tuple(service for service in SERVICES if service != "evaluation-service")


def folder(scope):
    if scope == "infra":
        return ROOT / "infrastructure"
    if scope not in SERVICES:
        raise SystemExit("Unknown environment scope")
    return ROOT / "backend" / scope


def read(path, required=True):
    if not path.exists():
        if required:
            raise SystemExit("Missing " + str(path.relative_to(ROOT)) + "; run scripts/init-local-env.sh")
        return {}
    result = {}
    for line in path.read_text().splitlines():
        if not line or line.startswith("#"):
            continue
        key, separator, value = line.partition("=")
        if not separator or not re.fullmatch(r"[A-Z][A-Z0-9_]*", key) or any(c in value for c in ("\x00", "\r", "\n")):
            raise SystemExit("Invalid data-only env format in " + str(path.relative_to(ROOT)))
        if key in result:
            raise SystemExit("Duplicate environment key in " + str(path.relative_to(ROOT)))
        result[key] = value
    return result


def template(scope):
    return read(folder(scope) / ".env.example")


def load(scope):
    values = read(folder(scope) / ".env")
    unexpected = set(values) - set(template(scope))
    if unexpected:
        raise SystemExit("Unexpected keys in " + str((folder(scope) / ".env").relative_to(ROOT)) + "; use that scope's template")
    return values


def content(values):
    return "# Local configuration. Do not commit or share.\n" + "".join(key + "=" + value + "\n" for key, value in values.items())


def create(path, values):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "w") as output:
        output.write(content(values))


def update(scope, additions):
    path = folder(scope) / ".env"
    values = load(scope)
    for key, value in additions.items():
        if key not in template(scope):
            raise SystemExit("Key does not belong to " + scope)
        if values.get(key) and values[key] != value:
            raise SystemExit("Existing configuration differs in " + scope + "; coordinate changes explicitly")
        values[key] = value
    fd, name = tempfile.mkstemp(prefix=".env.update-", dir=path.parent)
    try:
        with os.fdopen(fd, "w") as output:
            output.write(content(values))
        os.replace(name, path)
    finally:
        if Path(name).exists():
            Path(name).unlink()


def rooted(value):
    path = Path(value)
    return path if path.is_absolute() else ROOT / path


def credential(path, legacy=None):
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    if not path.exists():
        value = legacy.read_text().strip() if legacy and legacy.exists() else secrets.token_urlsafe(32)
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, "w") as output:
            output.write(value)
    value = path.read_text().strip()
    if not re.fullmatch(r"[A-Za-z0-9_-]{43}", value):
        raise SystemExit("Invalid existing local caller credential; refusing overwrite")
    return value


def clean_environment(docker=False):
    allowed = {"PATH", "JAVA_HOME", "HOME", "USER", "TMPDIR", "TMP", "TEMP", "LANG", "TZ", "TERM", "COLORTERM", "SYSTEMROOT", "SystemRoot", "WINDIR", "COMSPEC", "PATHEXT", "SSL_CERT_FILE", "SSL_CERT_DIR"}
    if docker:
        allowed.update({"DOCKER_HOST", "DOCKER_CONTEXT", "DOCKER_TLS_VERIFY", "DOCKER_CERT_PATH", "DOCKER_CONFIG"})
    return {key: value for key, value in os.environ.items() if key in allowed or key.startswith("LC_")}

#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODULE="${1:?Usage: run-service.sh <module>}"
case "$MODULE" in api-gateway|user-service|problem-service|submission-service|evaluation-service|battle-service|recommendation-service) ;; *) echo 'Unknown service' >&2; exit 2;; esac
JAR="$ROOT/backend/$MODULE/target/$MODULE-0.1.0-SNAPSHOT.jar"
[[ -f "$JAR" ]] || { echo 'Package backend first: cd backend && ./mvnw -DskipTests package' >&2; exit 1; }
exec python3 "$ROOT/scripts/local-env.py" "$MODULE" java -jar "$JAR"

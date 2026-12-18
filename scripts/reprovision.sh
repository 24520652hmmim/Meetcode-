#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
"$ROOT/scripts/compose.sh" build rabbit-provision
for service in postgres-provision mongo-provision rabbit-provision minio-provision; do
    "$ROOT/scripts/compose.sh" run --rm "$service"
done

#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
for service in postgres-provision mongo-provision rabbit-provision minio-provision; do
    python3 "$ROOT/scripts/compose.py" run --rm "$service"
done

#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
"$ROOT/scripts/compose.sh" up --build -d --wait --wait-timeout 180 postgres mongodb redis rabbitmq minio
"$ROOT/scripts/reprovision.sh"

#!/usr/bin/env bash
# Re-seed the running local Compose project's Nacos using the same route and
# authority checks as normal startup. Keep services and volumes in place.
set -euo pipefail

deploy_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ ${REHEALTH_RUNTIME_MODE:-development} != development ]]; then
  echo "This helper is for the local development profile." >&2
  exit 1
fi

REHEALTH_RUNTIME_MODE=development docker compose \
  -f "$deploy_dir/docker-compose.yml" -f "$deploy_dir/docker-compose.local-infra.yml" \
  --profile development run --rm --no-deps nacos-seed

#!/usr/bin/env bash
set -euo pipefail

if [[ -s "/run/secrets/provider_credential" && "${REHEALTH_AGENT_PROVIDER_ENABLED:-false}" == "true" ]]; then
  export REHEALTH_PROVIDER_CREDENTIAL_FILE="/run/secrets/provider_credential"
else
  unset REHEALTH_PROVIDER_CREDENTIAL_FILE || true
fi

exec uvicorn app.main:app --host 0.0.0.0 --port 8000 --no-access-log

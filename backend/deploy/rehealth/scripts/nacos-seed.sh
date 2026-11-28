#!/bin/bash
# Container-native Nacos seeder (runs as a one-shot init container inside the
# compose network). Reaches Nacos by service name and pushes the local seed
# files. Idempotent: re-publishing identical content does not disturb services.
#
# Mounts:
#   /seed -> deployment-specific Nacos configuration, separated by runtime mode
set -euo pipefail

NACOS="http://nacos:8848"
NS="springboot3"
GROUP="DEFAULT_GROUP"
SEED_DIR="/seed"
ROUTE_DIR="/etc/rehealth/gateway"
auth=()

echo "[nacos-seed] waiting for Nacos at $NACOS ..."
i=0
while [ "$i" -lt 60 ]; do
  if curl -fsS "$NACOS/nacos/actuator/health" >/dev/null 2>&1; then
    echo "[nacos-seed] Nacos is up."
    break
  fi
  i=$((i + 1))
  sleep 2
done
if [ "$i" -eq 60 ]; then
  echo "[nacos-seed] Nacos is unavailable" >&2
  exit 1
fi

case "$REHEALTH_RUNTIME_MODE:$NACOS_AUTH_ENABLE" in
  production:true|staging:true|development:true|development:false) ;;
  *) echo "[nacos-seed] invalid runtime/auth setting" >&2; exit 1 ;;
esac

if [ "$NACOS_AUTH_ENABLE" = true ]; then
  token=$(curl -fsS -X POST "$NACOS/nacos/v1/auth/login" \
    --data-urlencode "username=$(cat /run/secrets/nacos_seed_username)" \
    --data-urlencode "password=$(cat /run/secrets/nacos_seed_password)" |
    sed -n 's/.*"accessToken"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
  if [ -z "$token" ]; then
    echo "[nacos-seed] Nacos authentication failed" >&2
    exit 1
  fi
  auth=(--data-urlencode "accessToken=$token")
fi

seed() {
  local did="$1" file="$2" type="$3" response
  if [ ! -f "$file" ]; then
    if [ "$REHEALTH_RUNTIME_MODE" != development ]; then
      echo "[nacos-seed] missing $file" >&2
      exit 1
    fi
    echo "[nacos-seed] WARN: missing $file, skip $did" >&2
    return
  fi
  echo "[nacos-seed] publishing $did ($type)"
  response=$(curl -fsS -X POST "$NACOS/nacos/v1/cs/configs" \
    "${auth[@]}" \
    --data-urlencode "dataId=$did" \
    --data-urlencode "group=$GROUP" \
    --data-urlencode "tenant=$NS" \
    --data-urlencode "type=$type" \
    --data-urlencode "content@$file")
  if [ "$response" != true ]; then
    echo "[nacos-seed] Nacos rejected $did" >&2
    exit 1
  fi
  echo "[nacos-seed] $did OK"
}

profile_seed="$SEED_DIR/jeecg-$REHEALTH_RUNTIME_MODE.yaml"
if [ "$REHEALTH_RUNTIME_MODE" = development ] && [ ! -f "$profile_seed" ]; then
  profile_seed="$SEED_DIR/jeecg-dev.yaml"
fi
routes="$ROUTE_DIR/rehealth-routes.json"
if [ -e "$ROUTE_DIR/deployment-audit.json" ]; then
  if ! grep -Eq '"authority"[[:space:]]*:[[:space:]]*"timescale"' "$ROUTE_DIR/deployment-audit.json"; then
    echo "[nacos-seed] invalid telemetry authority audit" >&2
    exit 1
  fi
  if ! grep -Fq '"rehealth-device-telemetry"' "$routes"; then
    echo "[nacos-seed] approved Device Service route is missing" >&2
    exit 1
  fi
elif grep -Fq '"rehealth-device-telemetry"' "$routes"; then
  echo "[nacos-seed] Device Service route requires the cutover audit" >&2
  exit 1
fi
seed "jeecg.yaml" "$SEED_DIR/jeecg.yaml" "yaml"
seed "jeecg-$REHEALTH_RUNTIME_MODE.yaml" "$profile_seed" "yaml"
if [ "$REHEALTH_RUNTIME_MODE" = development ]; then
  # Host-launched Maven dev clients still use the original data ID.
  seed "jeecg-dev.yaml" "$profile_seed" "yaml"
fi
seed "gateway-router.json" "$routes" "json"

echo "[nacos-seed] complete."

#!/usr/bin/env bash
set -euo pipefail

# Hot-import external secrets (DeepSeek / Vision / Aliyun SMS) and/or database dumps from the old Mac package
# Usage:
#   bash /home/lab/apps/rehealth/ops/import-mac-bundle.sh \
#     [--secrets-dir /path/to/mac-secrets] \
#     [--mysql-dump /path/to/rehealth_software.sql(.gz)] \
#     [--pg-dump /path/to/rehealth_hardware.sql|.pgdump] \
#     [--enable-vision] [--enable-real-sms --sms-sign "签名名"]

APP_DIR="/home/lab/apps/rehealth"
SECRETS_DST="/home/lab/data/rehealth/secrets"
ENV_FILE="${APP_DIR}/.env"

SRC_SECRETS=""
MYSQL_DUMP=""
PG_DUMP=""
ENABLE_VISION="false"
ENABLE_REAL_SMS="false"
SMS_SIGN=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --secrets-dir) SRC_SECRETS="$2"; shift 2 ;;
    --mysql-dump) MYSQL_DUMP="$2"; shift 2 ;;
    --pg-dump) PG_DUMP="$2"; shift 2 ;;
    --enable-vision) ENABLE_VISION="true"; shift ;;
    --enable-real-sms) ENABLE_REAL_SMS="true"; shift ;;
    --sms-sign) SMS_SIGN="$2"; shift 2 ;;
    -h|--help)
      sed -n '3,12p' "$0"
      exit 0
      ;;
    *) echo "[ERROR] Unknown option: $1" >&2; exit 1 ;;
  esac
done

echo "=== [1/4] Pre-import safety backup ==="
bash "${APP_DIR}/ops/backup.sh"

if [[ -n "${SRC_SECRETS}" ]]; then
  echo "=== [2/4] Importing external provider secrets from ${SRC_SECRETS} ==="
  # Deliberately ONLY imports external API secrets so 190 internal DB/Redis passwords stay consistent with existing volumes
  for name in provider_credential vision_provider_credential aliyun_sms_access_key_id aliyun_sms_access_key_secret; do
    if [[ -s "${SRC_SECRETS}/${name}" ]]; then
      tr -d '\r\n' < "${SRC_SECRETS}/${name}" > "${SECRETS_DST}/${name}"
      chmod 644 "${SECRETS_DST}/${name}"
      echo "[IMPORTED] ${name} ($(wc -c < "${SECRETS_DST}/${name}") bytes)"
    fi
  done
fi

if [[ "${ENABLE_VISION}" == "true" ]]; then
  sed -i 's/^REHEALTH_VISION_ENABLED=.*/REHEALTH_VISION_ENABLED=true/' "${ENV_FILE}"
  echo "[UPDATED] REHEALTH_VISION_ENABLED=true"
fi

if [[ "${ENABLE_REAL_SMS}" == "true" ]]; then
  sed -i 's/^JEECG_SMS_DEV_MODE=.*/JEECG_SMS_DEV_MODE=false/' "${ENV_FILE}"
  sed -i 's/^JEECG_SMS_DYPNS_ENABLED=.*/JEECG_SMS_DYPNS_ENABLED=true/' "${ENV_FILE}"
  if [[ -n "${SMS_SIGN}" ]]; then
    sed -i "s|^JEECG_SMS_DYPNS_SIGN_NAME=.*|JEECG_SMS_DYPNS_SIGN_NAME=${SMS_SIGN}|" "${ENV_FILE}"
  fi
  echo "[UPDATED] Real Aliyun Dypnsapi SMS enabled"
fi

if [[ -n "${MYSQL_DUMP}" ]]; then
  echo "=== [3/4] Restoring MySQL dump ${MYSQL_DUMP} ==="
  SW_PW="$(tr -d '\r\n' < "${SECRETS_DST}/software_db_password")"
  if [[ "${MYSQL_DUMP}" == *.gz ]]; then
    gunzip -c "${MYSQL_DUMP}" | docker exec -i -e MYSQL_PWD="${SW_PW}" rehealth-software-db mysql --default-character-set=utf8mb4 -u rehealth_software rehealth_software
  else
    docker exec -i -e MYSQL_PWD="${SW_PW}" rehealth-software-db mysql --default-character-set=utf8mb4 -u rehealth_software rehealth_software < "${MYSQL_DUMP}"
  fi
  bash "${APP_DIR}/ops/init-190-databases.sh" --skip-qa-seed
fi

if [[ -n "${PG_DUMP}" ]]; then
  echo "=== [3/4] Restoring TimescaleDB dump ${PG_DUMP} ==="
  HW_PW="$(tr -d '\r\n' < "${SECRETS_DST}/hardware_db_password")"
  if [[ "${PG_DUMP}" == *.pgdump || "${PG_DUMP}" == *.dump ]]; then
    docker exec -i -e PGPASSWORD="${HW_PW}" rehealth-hardware-db pg_restore -U rehealth_hardware -d rehealth_hardware --clean --if-exists < "${PG_DUMP}"
  elif [[ "${PG_DUMP}" == *.gz ]]; then
    gunzip -c "${PG_DUMP}" | docker exec -i -e PGPASSWORD="${HW_PW}" rehealth-hardware-db psql -U rehealth_hardware -d rehealth_hardware
  else
    docker exec -i -e PGPASSWORD="${HW_PW}" rehealth-hardware-db psql -U rehealth_hardware -d rehealth_hardware < "${PG_DUMP}"
  fi
fi

echo "=== [4/4] Recreating application containers to pick up updated secrets/config ==="
docker compose -f "${APP_DIR}/docker-compose.190.yml" --env-file "${ENV_FILE}" up -d --force-recreate jeecg-boot device-service model-service
sleep 10
bash "${APP_DIR}/ops/healthcheck.sh"

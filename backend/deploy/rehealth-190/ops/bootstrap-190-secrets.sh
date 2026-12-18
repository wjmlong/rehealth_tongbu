#!/usr/bin/env bash
set -euo pipefail

SECRETS_DIR="/home/lab/data/rehealth/secrets"
ENV_FILE="/home/lab/apps/rehealth/.env"

mkdir -p "${SECRETS_DIR}"
chmod 700 "${SECRETS_DIR}"

# Keep parent secrets directory strictly 0700 (root-only traversal on host),
# while individual secret files are 0644 so Docker bind-mounted /run/secrets/* are readable by non-root container users.
for name in software_db_password software_db_root_password hardware_db_password redis_password internal_service_credential; do
  target="${SECRETS_DIR}/${name}"
  if [[ ! -s "${target}" ]]; then
    (umask 077; openssl rand -hex 24 > "${target}")
    chmod 644 "${target}"
    echo "[GENERATED] ${target}"
  else
    chmod 644 "${target}"
    echo "[PRESERVED] ${target}"
  fi
done

# Optional external provider secrets (0-byte placeholders until Mac secrets are imported)
for name in provider_credential vision_provider_credential aliyun_sms_access_key_id aliyun_sms_access_key_secret; do
  target="${SECRETS_DIR}/${name}"
  if [[ ! -e "${target}" ]]; then
    (umask 077; : > "${target}")
    chmod 644 "${target}"
    echo "[PLACEHOLDER] ${target}"
  else
    chmod 644 "${target}"
  fi
done

chown -R 1000:1000 /home/lab/data/rehealth/kafka
chmod 755 /home/lab/data/rehealth/models
chmod 644 /home/lab/data/rehealth/models/* 2>/dev/null || true

if [[ ! -f "${ENV_FILE}" ]]; then
  cat > "${ENV_FILE}" <<'EOF'
# ReHealth 190 Server Production/Staging-QA Runtime Config
# Secrets are NEVER stored here; place keys in /home/lab/data/rehealth/secrets/
REHEALTH_RUNTIME_MODE=development
REHEALTH_INSURANCE_TENANT_MEMBERSHIP_DEV_SCOPE_ENABLED=true
REHEALTH_QA_SYNTHETIC_ATTRIBUTION_HISTORY_ENABLED=true

# Health chat & intervention LLM (activate by filling secrets/provider_credential)
REHEALTH_HEALTH_AGENT_ENGINE=langchain4j
REHEALTH_LLM_BASE_URL=https://api.deepseek.com
REHEALTH_LLM_MODEL=deepseek-v4-flash
REHEALTH_LLM_MAX_TOKENS=1600
REHEALTH_AGENT_PROVIDER_ENABLED=false
REHEALTH_AGENT_PROVIDER_BASE_URL=https://api.deepseek.com
REHEALTH_AGENT_PROVIDER_MODEL=deepseek-v4-flash

# Vision photo food/OCR analysis (activate by filling secrets/vision_provider_credential and setting true)
REHEALTH_VISION_ENABLED=false
REHEALTH_VISION_BASE_URL=https://api.openai.com/v1
REHEALTH_VISION_MODEL=gpt-5.6-luna
REHEALTH_VISION_TIMEOUT_SECONDS=75

# SMS Registration: JEECG_SMS_DEV_MODE=true accepts fixed code 123456 without Aliyun SMS.
# Switch to JEECG_SMS_DEV_MODE=false + JEECG_SMS_DYPNS_ENABLED=true once Aliyun Dypnsapi secrets & sign name are imported.
JEECG_SMS_DEV_MODE=true
JEECG_SMS_DYPNS_ENABLED=false
JEECG_SMS_DYPNS_SIGN_NAME=
JEECG_SMS_DYPNS_REGISTER_TEMPLATE_CODE=100001
JEECG_SMS_DYPNS_SCHEME_NAME=rehealth-register
JEECG_SMS_DYPNS_CODE_LENGTH=6
JEECG_SMS_DYPNS_VALID_MINUTES=5
JEECG_SMS_DYPNS_INTERVAL_SECONDS=60
JEECG_SMS_ALIYUN_ENABLED=false
JEECG_SMS_ALIYUN_SIGN_NAME=
JEECG_SMS_ALIYUN_LOGIN_TEMPLATE_CODE=

# Viomi Cloud Watch
REHEALTH_VIOMI_ENABLED=true
REHEALTH_VIOMI_APP_ID=
REHEALTH_VIOMI_APP_KEY=
REHEALTH_VIOMI_COMMAND_HEART_RATE=0
REHEALTH_VIOMI_COMMAND_BLOOD_PRESSURE=0
REHEALTH_VIOMI_COMMAND_BLOOD_OXYGEN=0
EOF
  chmod 600 "${ENV_FILE}"
  echo "[CREATED] ${ENV_FILE}"
else
  echo "[PRESERVED] ${ENV_FILE}"
fi

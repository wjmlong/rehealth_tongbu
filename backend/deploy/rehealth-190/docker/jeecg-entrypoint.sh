#!/usr/bin/env bash
set -euo pipefail

read_secret() {
  local p="/run/secrets/$1"
  if [[ ! -s "${p}" ]]; then
    echo "[ERROR] Missing or empty required secret: ${p}" >&2
    exit 1
  fi
  tr -d '\r\n' < "${p}" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//'
}

SOFTWARE_PASSWORD="$(read_secret software_db_password)"
REDIS_PASSWORD="$(read_secret redis_password)"

export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_PASSWORD="${SOFTWARE_PASSWORD}"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_HARDWARE_PASSWORD="${SOFTWARE_PASSWORD}"
export SPRING_DATA_REDIS_PASSWORD="${REDIS_PASSWORD}"
export JEECG_REDISSON_PASSWORD="${REDIS_PASSWORD}"

if [[ -s "/run/secrets/provider_credential" ]]; then
  export REHEALTH_LLM_API_KEY_FILE="/run/secrets/provider_credential"
else
  unset REHEALTH_LLM_API_KEY_FILE || true
fi

if [[ "${REHEALTH_VISION_ENABLED:-false}" == "true" && -s "/run/secrets/vision_provider_credential" ]]; then
  export REHEALTH_VISION_API_KEY_FILE="/run/secrets/vision_provider_credential"
else
  export REHEALTH_VISION_ENABLED="false"
  unset REHEALTH_VISION_API_KEY_FILE || true
fi

if [[ -s "/run/secrets/aliyun_sms_access_key_id" && -s "/run/secrets/aliyun_sms_access_key_secret" ]]; then
  export JEECG_SMS_DYPNS_ACCESS_KEY_ID_FILE="/run/secrets/aliyun_sms_access_key_id"
  export JEECG_SMS_DYPNS_ACCESS_KEY_SECRET_FILE="/run/secrets/aliyun_sms_access_key_secret"
  export JEECG_SMS_ALIYUN_ACCESS_KEY_ID_FILE="/run/secrets/aliyun_sms_access_key_id"
  export JEECG_SMS_ALIYUN_ACCESS_KEY_SECRET_FILE="/run/secrets/aliyun_sms_access_key_secret"
fi

exec java \
  -Xms512m \
  -Xmx1536m \
  -Djava.security.egd=file:/dev/urandom \
  -Duser.timezone=Asia/Shanghai \
  -jar /opt/rehealth/app.jar \
  --server.address=0.0.0.0 \
  --server.port=8080 \
  --rehealth.runtime.mode="${REHEALTH_RUNTIME_MODE:-development}" \
  --rehealth.insurance.tenant-membership-dev-scope-enabled="${REHEALTH_INSURANCE_TENANT_MEMBERSHIP_DEV_SCOPE_ENABLED:-true}" \
  --spring.config.additional-location=file:///opt/rehealth/config/application-dev.yml

#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../../.." && pwd)"
RUNTIME_DIR="${SCRIPT_DIR}/.local-runtime"
SECRETS_DIR="${SCRIPT_DIR}/secrets"
ENV_FILE="${SCRIPT_DIR}/.env"

mkdir -p "${RUNTIME_DIR}"

require_file() {
  local path="$1"
  if [[ ! -f "${path}" ]]; then
    echo "[ERROR] Required local file is missing: ${path}" >&2
    exit 1
  fi
}

require_nonempty_secret() {
  local name="$1"
  local path="${SECRETS_DIR}/${name}"
  require_file "${path}"
  if [[ ! -s "${path}" ]]; then
    echo "[ERROR] Required secret file is empty: ${path}" >&2
    exit 1
  fi
  tr -d '\r' < "${path}" | tr -d '\n' | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//'
}

read_local_setting() {
  local name="$1"
  local default_value="$2"
  if [[ ! -f "${ENV_FILE}" ]]; then
    printf '%s\n' "${default_value}"
    return 0
  fi
  local raw
  raw="$(awk -v key="${name}" '
    {
      sub(/\r$/, "")
      line = $0
      sub(/^[[:space:]]+/, "", line)
      if (index(line, key "=") == 1) {
        val = substr(line, length(key) + 2)
        gsub(/^[[:space:]]+|[[:space:]]+$/, "", val)
        found = val
        has = 1
      }
    }
    END {
      if (has) print found
    }
  ' "${ENV_FILE}")"
  if [[ -n "${raw}" ]]; then
    printf '%s\n' "${raw}"
  else
    # Preserve explicit empty key in .env vs missing key by checking presence
    if grep -qE "^[[:space:]]*${name}=" "${ENV_FILE}"; then
      printf '%s\n' ""
    else
      printf '%s\n' "${default_value}"
    fi
  fi
}

read_local_setting_or_env() {
  local name="$1"
  local default_value="$2"
  local current="${!name:-}"
  local fallback="${default_value}"
  if [[ -n "${current// }" ]]; then
    fallback="${current}"
  fi
  read_local_setting "${name}" "${fallback}"
}

resolve_python_bin() {
  if [[ -x "${REPO_ROOT}/model-service/.venv/bin/python" ]]; then
    printf '%s\n' "${REPO_ROOT}/model-service/.venv/bin/python"
    return 0
  fi
  if [[ -x "${REPO_ROOT}/model-service/.venv/bin/python3" ]]; then
    printf '%s\n' "${REPO_ROOT}/model-service/.venv/bin/python3"
    return 0
  fi
  if command -v python3 >/dev/null 2>&1; then
    command -v python3
    return 0
  fi
  return 1
}

resolve_java_bin() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    printf '%s\n' "${JAVA_HOME}/bin/java"
    return 0
  fi
  if [[ -x "/opt/homebrew/opt/openjdk@17/bin/java" ]]; then
    printf '%s\n' "/opt/homebrew/opt/openjdk@17/bin/java"
    return 0
  fi
  if [[ -x "/usr/local/opt/openjdk@17/bin/java" ]]; then
    printf '%s\n' "/usr/local/opt/openjdk@17/bin/java"
    return 0
  fi
  if command -v /usr/libexec/java_home >/dev/null 2>&1; then
    local jhome
    jhome="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
    if [[ -n "${jhome}" && -x "${jhome}/bin/java" ]]; then
      printf '%s\n' "${jhome}/bin/java"
      return 0
    fi
  fi
  if command -v java >/dev/null 2>&1; then
    command -v java
    return 0
  fi
  return 1
}

is_managed_process_running() {
  local name="$1"
  local pid_file="${RUNTIME_DIR}/${name}.pid"
  if [[ ! -f "${pid_file}" ]]; then
    return 1
  fi
  local managed_pid
  managed_pid="$(tr -d '[:space:]' < "${pid_file}")"
  if [[ -n "${managed_pid}" ]] && kill -0 "${managed_pid}" 2>/dev/null; then
    return 0
  fi
  return 1
}

start_managed_process() {
  local name="$1"
  local workdir="$2"
  local expected_port="$3"
  shift 3

  if is_managed_process_running "${name}"; then
    echo "${name} is already running."
    return 0
  fi

  if [[ "${expected_port}" -gt 0 ]]; then
    local existing_pids
    existing_pids="$(lsof -nP -iTCP:"${expected_port}" -sTCP:LISTEN -t 2>/dev/null | tr '\n' ' ' | sed 's/[[:space:]]*$//' || true)"
    if [[ -n "${existing_pids}" ]]; then
      echo "[ERROR] ${name} cannot start because port ${expected_port} is already owned by PID(s) ${existing_pids}. Stop the stale process before retrying." >&2
      exit 1
    fi
  fi

  local out_log="${RUNTIME_DIR}/${name}.out.log"
  local err_log="${RUNTIME_DIR}/${name}.err.log"
  local pid_file="${RUNTIME_DIR}/${name}.pid"

  (
    cd "${workdir}"
    nohup "$@" > "${out_log}" 2> "${err_log}" < /dev/null &
    echo $! > "${pid_file}"
  )
  echo "${name} started (PID $(cat "${pid_file}"))."
}

PYTHON_BIN="$(resolve_python_bin || true)"
JAVA_BIN="$(resolve_java_bin || true)"

if [[ -z "${PYTHON_BIN}" || ! -x "${PYTHON_BIN}" ]]; then
  echo "[ERROR] Python executable not found (checked model-service/.venv/bin/python and python3)." >&2
  exit 1
fi
if [[ -z "${JAVA_BIN}" || ! -x "${JAVA_BIN}" ]]; then
  echo "[ERROR] Java (>=17) executable not found." >&2
  exit 1
fi
if ! command -v lsof >/dev/null 2>&1; then
  echo "[ERROR] lsof is required to check listening ports." >&2
  exit 1
fi

INTERNAL_CREDENTIAL_FILE="${SECRETS_DIR}/internal_service_credential"
require_file "${INTERNAL_CREDENTIAL_FILE}"
if [[ ! -s "${INTERNAL_CREDENTIAL_FILE}" ]]; then
  echo "[ERROR] Required secret file is empty: ${INTERNAL_CREDENTIAL_FILE}" >&2
  exit 1
fi

PROVIDER_CREDENTIAL_FILE="${SECRETS_DIR}/provider_credential"
VISION_CREDENTIAL_FILE="${SECRETS_DIR}/vision_provider_credential"
LOCAL_AI_CONFIG="${REPO_ROOT}/model-service/config/ai-chat.local.yml"

JEECG_HTTPS_PROXY_ENABLED="$(read_local_setting REHEALTH_JEECG_HTTPS_PROXY_ENABLED false | tr '[:upper:]' '[:lower:]')"
if [[ "${JEECG_HTTPS_PROXY_ENABLED}" != "true" && "${JEECG_HTTPS_PROXY_ENABLED}" != "false" ]]; then
  echo "[ERROR] REHEALTH_JEECG_HTTPS_PROXY_ENABLED must be true or false" >&2
  exit 1
fi

JEECG_PROXY_ARGS=()
if [[ "${JEECG_HTTPS_PROXY_ENABLED}" == "true" ]]; then
  JEECG_HTTPS_PROXY_HOST="$(read_local_setting REHEALTH_JEECG_HTTPS_PROXY_HOST '')"
  JEECG_HTTPS_PROXY_PORT="$(read_local_setting REHEALTH_JEECG_HTTPS_PROXY_PORT '')"
  if [[ -z "${JEECG_HTTPS_PROXY_HOST}" || "${JEECG_HTTPS_PROXY_HOST}" =~ [[:space:]] || "${JEECG_HTTPS_PROXY_HOST}" == *"://"* ]]; then
    echo "[ERROR] REHEALTH_JEECG_HTTPS_PROXY_HOST must be a host name or IP address without a URL scheme" >&2
    exit 1
  fi
  if ! [[ "${JEECG_HTTPS_PROXY_PORT}" =~ ^[0-9]{1,5}$ ]] || [[ "${JEECG_HTTPS_PROXY_PORT}" -lt 1 || "${JEECG_HTTPS_PROXY_PORT}" -gt 65535 ]]; then
    echo "[ERROR] REHEALTH_JEECG_HTTPS_PROXY_PORT must be a valid TCP port" >&2
    exit 1
  fi
  JEECG_PROXY_ARGS=(
    "-Dhttps.proxyHost=${JEECG_HTTPS_PROXY_HOST}"
    "-Dhttps.proxyPort=${JEECG_HTTPS_PROXY_PORT}"
    "-Dhttp.nonProxyHosts=localhost|127.*|[::1]"
  )
fi

export REHEALTH_RUNTIME_MODE="development"
export REHEALTH_MODEL_DIR="${REPO_ROOT}/model-service/models"
export REHEALTH_AGENT_INTERNAL_TOKEN_FILE="${INTERNAL_CREDENTIAL_FILE}"
export REHEALTH_HEALTH_AGENT_ENGINE="$(read_local_setting REHEALTH_HEALTH_AGENT_ENGINE langchain4j)"
export REHEALTH_LLM_BASE_URL="$(read_local_setting REHEALTH_LLM_BASE_URL https://api.deepseek.com)"
export REHEALTH_LLM_MODEL="$(read_local_setting REHEALTH_LLM_MODEL deepseek-v4-flash)"

if [[ -s "${PROVIDER_CREDENTIAL_FILE}" ]]; then
  export REHEALTH_LLM_API_KEY_FILE="${PROVIDER_CREDENTIAL_FILE}"
else
  unset REHEALTH_LLM_API_KEY_FILE || true
  echo "[WARN] secrets/provider_credential is empty; health chat AI will not respond until a DeepSeek API key is placed in ${PROVIDER_CREDENTIAL_FILE}."
fi

export REHEALTH_VISION_ENABLED="$(read_local_setting REHEALTH_VISION_ENABLED false)"
export REHEALTH_VISION_BASE_URL="$(read_local_setting REHEALTH_VISION_BASE_URL https://api.openai.com/v1)"
export REHEALTH_VISION_MODEL="$(read_local_setting REHEALTH_VISION_MODEL gpt-5.6-luna)"
export REHEALTH_VISION_PROXY_HOST="$(read_local_setting REHEALTH_VISION_PROXY_HOST '')"
export REHEALTH_VISION_PROXY_PORT="$(read_local_setting REHEALTH_VISION_PROXY_PORT 0)"
export REHEALTH_VISION_TIMEOUT_SECONDS="$(read_local_setting REHEALTH_VISION_TIMEOUT_SECONDS 75)"
export REHEALTH_VISION_MAX_TOKENS="$(read_local_setting REHEALTH_VISION_MAX_TOKENS 1200)"

if [[ "${REHEALTH_VISION_ENABLED}" == "true" ]]; then
  require_file "${VISION_CREDENTIAL_FILE}"
  if [[ ! -s "${VISION_CREDENTIAL_FILE}" ]]; then
    echo "[ERROR] REHEALTH_VISION_ENABLED=true requires non-empty ${VISION_CREDENTIAL_FILE}" >&2
    exit 1
  fi
  export REHEALTH_VISION_API_KEY_FILE="${VISION_CREDENTIAL_FILE}"
else
  unset REHEALTH_VISION_API_KEY_FILE || true
fi

if [[ -f "${LOCAL_AI_CONFIG}" ]]; then
  export REHEALTH_LOCAL_CONFIG_FILE="${LOCAL_AI_CONFIG}"
  unset REHEALTH_AGENT_PROVIDER_ENABLED REHEALTH_AGENT_PROVIDER_BASE_URL REHEALTH_AGENT_PROVIDER_MODEL REHEALTH_PROVIDER_CREDENTIAL_FILE || true
else
  unset REHEALTH_LOCAL_CONFIG_FILE || true
  AGENT_PROVIDER_ENABLED="$(read_local_setting REHEALTH_AGENT_PROVIDER_ENABLED false)"
  export REHEALTH_AGENT_PROVIDER_ENABLED="${AGENT_PROVIDER_ENABLED}"
  export REHEALTH_AGENT_PROVIDER_BASE_URL="$(read_local_setting REHEALTH_AGENT_PROVIDER_BASE_URL https://api.deepseek.com)"
  export REHEALTH_AGENT_PROVIDER_MODEL="$(read_local_setting REHEALTH_AGENT_PROVIDER_MODEL deepseek-v4-flash)"
  if [[ "${AGENT_PROVIDER_ENABLED}" == "true" && -s "${PROVIDER_CREDENTIAL_FILE}" ]]; then
    export REHEALTH_PROVIDER_CREDENTIAL_FILE="${PROVIDER_CREDENTIAL_FILE}"
  else
    unset REHEALTH_PROVIDER_CREDENTIAL_FILE || true
    if [[ "${AGENT_PROVIDER_ENABLED}" == "true" ]]; then
      echo "[WARN] REHEALTH_AGENT_PROVIDER_ENABLED=true but secrets/provider_credential is empty; model-service health-agent provider stays unconfigured."
    fi
  fi
fi

start_managed_process \
  "model-service" \
  "${REPO_ROOT}/model-service" \
  8000 \
  "${PYTHON_BIN}" -m uvicorn app.main:app --host 127.0.0.1 --port 8000 --no-access-log

export PYTHONPATH="${REPO_ROOT}/rehealth-algorithms"
export REHEALTH_INTERNAL_SERVICE_CREDENTIAL_FILE="${INTERNAL_CREDENTIAL_FILE}"
start_managed_process \
  "pias" \
  "${REPO_ROOT}/rehealth-algorithms" \
  8010 \
  "${PYTHON_BIN}" -m uvicorn api.production_main:app --host 127.0.0.1 --port 8010 --no-access-log

SOFTWARE_PASSWORD="$(require_nonempty_secret software_db_password)"
REDIS_PASSWORD="$(require_nonempty_secret redis_password)"

export SPRING_PROFILES_ACTIVE="development"
export SPRING_QUARTZ_PROPERTIES_ORG_QUARTZ_JOBSTORE_TABLEPREFIX="qrtz_"
export SPRING_CLOUD_NACOS_CONFIG_ENABLED="false"
export SPRING_CLOUD_NACOS_DISCOVERY_ENABLED="false"
export SPRING_CLOUD_NACOS_CONFIG_IMPORT_CHECK_ENABLED="false"
export SPRING_DATASOURCE_DYNAMIC_PRIMARY="master"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_URL="jdbc:mysql://127.0.0.1:3306/rehealth_software?characterEncoding=UTF-8&useUnicode=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_USERNAME="rehealth_software"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_PASSWORD="${SOFTWARE_PASSWORD}"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_HARDWARE_URL="${SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_URL}"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_HARDWARE_USERNAME="rehealth_software"
export SPRING_DATASOURCE_DYNAMIC_DATASOURCE_HARDWARE_PASSWORD="${SOFTWARE_PASSWORD}"
export SPRING_DATA_REDIS_HOST="127.0.0.1"
export SPRING_DATA_REDIS_PORT="6379"
export SPRING_DATA_REDIS_PASSWORD="${REDIS_PASSWORD}"
export JEECG_REDISSON_ADDRESS="127.0.0.1:6379"
export JEECG_REDISSON_PASSWORD="${REDIS_PASSWORD}"
export REHEALTH_SOFTWARE_DB_ENABLED="true"
export REHEALTH_QA_SYNTHETIC_ATTRIBUTION_HISTORY_ENABLED="true"

DEVICE_SERVICE_PORT="$(read_local_setting_or_env REHEALTH_DEVICE_SERVICE_PORT 8091)"
if ! [[ "${DEVICE_SERVICE_PORT}" =~ ^[0-9]{1,5}$ ]] || [[ "${DEVICE_SERVICE_PORT}" -lt 1 || "${DEVICE_SERVICE_PORT}" -gt 65535 ]]; then
  echo "[ERROR] REHEALTH_DEVICE_SERVICE_PORT must be a valid TCP port" >&2
  exit 1
fi

export REHEALTH_DEVICE_SERVICE_ENABLED="true"
export REHEALTH_DEVICE_SERVICE_BASE_URL="http://127.0.0.1:${DEVICE_SERVICE_PORT}"
export REHEALTH_TIMESCALE_ENABLED="true"
export REHEALTH_MODEL_SERVICE_BASE_URL="http://127.0.0.1:8000"
export REHEALTH_REQUIRE_REAL_MODEL="true"
export REHEALTH_ATTRIBUTION_SERVICE_BASE_URL="http://127.0.0.1:8010"
export REHEALTH_ATTRIBUTION_MODE="pias"
export REHEALTH_ATTRIBUTION_PROVENANCE="pias"
export REHEALTH_KAFKA_CONSUMER_ENABLED="true"
export SPRING_KAFKA_BOOTSTRAP_SERVERS="127.0.0.1:29092"

export JEECG_SMS_DEV_MODE="$(read_local_setting_or_env JEECG_SMS_DEV_MODE true)"
ALIYUN_ENABLED_FALLBACK="$(read_local_setting_or_env JEECG_SMS_ALIYUN_ENABLED false)"
export JEECG_SMS_DYPNS_ENABLED="$(read_local_setting_or_env JEECG_SMS_DYPNS_ENABLED "${ALIYUN_ENABLED_FALLBACK}")"
ALIYUN_SIGN_FALLBACK="$(read_local_setting_or_env JEECG_SMS_ALIYUN_SIGN_NAME '')"
export JEECG_SMS_DYPNS_SIGN_NAME="$(read_local_setting_or_env JEECG_SMS_DYPNS_SIGN_NAME "${ALIYUN_SIGN_FALLBACK}")"
export JEECG_SMS_DYPNS_ACCESS_KEY_ID_FILE="${SECRETS_DIR}/aliyun_sms_access_key_id"
export JEECG_SMS_DYPNS_ACCESS_KEY_SECRET_FILE="${SECRETS_DIR}/aliyun_sms_access_key_secret"
if [[ "$(printf '%s' "${JEECG_SMS_DEV_MODE}" | tr '[:upper:]' '[:lower:]')" == "false" ]]; then
  require_nonempty_secret aliyun_sms_access_key_id >/dev/null
  require_nonempty_secret aliyun_sms_access_key_secret >/dev/null
fi

export REHEALTH_VIOMI_ENABLED="$(read_local_setting_or_env REHEALTH_VIOMI_ENABLED true)"
export REHEALTH_VIOMI_APP_ID="$(read_local_setting_or_env REHEALTH_VIOMI_APP_ID '')"
export REHEALTH_VIOMI_APP_KEY="$(read_local_setting_or_env REHEALTH_VIOMI_APP_KEY '')"
export REHEALTH_VIOMI_REQUIRE_AUTH="$(read_local_setting_or_env REHEALTH_VIOMI_REQUIRE_AUTH true)"
export REHEALTH_VIOMI_USER_ID="$(read_local_setting_or_env REHEALTH_VIOMI_USER_ID viomi-gateway)"
export REHEALTH_VIOMI_SOURCE="$(read_local_setting_or_env REHEALTH_VIOMI_SOURCE viomi)"
export REHEALTH_VIOMI_BASE_URL="$(read_local_setting_or_env REHEALTH_VIOMI_BASE_URL https://openapi.miwitracker.com)"
export REHEALTH_VIOMI_CONNECT_TIMEOUT_SECONDS="$(read_local_setting_or_env REHEALTH_VIOMI_CONNECT_TIMEOUT_SECONDS 10)"
export REHEALTH_VIOMI_REQUEST_TIMEOUT_SECONDS="$(read_local_setting_or_env REHEALTH_VIOMI_REQUEST_TIMEOUT_SECONDS 30)"
export REHEALTH_VIOMI_PLAN_ENCRYPTION_SECRET="$(read_local_setting_or_env REHEALTH_VIOMI_PLAN_ENCRYPTION_SECRET '')"
export REHEALTH_VIOMI_COMMAND_HEART_RATE="$(read_local_setting_or_env REHEALTH_VIOMI_COMMAND_HEART_RATE 0)"
export REHEALTH_VIOMI_COMMAND_BLOOD_PRESSURE="$(read_local_setting_or_env REHEALTH_VIOMI_COMMAND_BLOOD_PRESSURE 0)"
export REHEALTH_VIOMI_COMMAND_BLOOD_OXYGEN="$(read_local_setting_or_env REHEALTH_VIOMI_COMMAND_BLOOD_OXYGEN 0)"

JEECG_JAR="${REPO_ROOT}/backend/jeecg-boot/jeecg-server-cloud/jeecg-system-cloud-start/target/jeecg-system-cloud-start-3.9.2.jar"
JEECG_CONFIG="${REPO_ROOT}/backend/jeecg-boot/jeecg-module-system/jeecg-system-start/src/main/resources/application-dev.yml"
require_file "${JEECG_JAR}"
require_file "${JEECG_CONFIG}"

JEECG_CMD=("${JAVA_BIN}")
if [[ ${#JEECG_PROXY_ARGS[@]} -gt 0 ]]; then
  JEECG_CMD+=("${JEECG_PROXY_ARGS[@]}")
fi
JEECG_CMD+=(
  "-Xms512m"
  "-Xmx1536m"
  "-jar"
  "${JEECG_JAR}"
  "--server.address=127.0.0.1"
  "--rehealth.runtime.mode=development"
  "--rehealth.insurance.tenant-membership-dev-scope-enabled=true"
  "--spring.config.additional-location=file://${JEECG_CONFIG}"
)

start_managed_process \
  "jeecg" \
  "$(dirname "${JEECG_JAR}")" \
  8080 \
  "${JEECG_CMD[@]}"

HARDWARE_PASSWORD_FILE="${SECRETS_DIR}/hardware_db_password"
require_nonempty_secret hardware_db_password >/dev/null

export REHEALTH_HARDWARE_DB_ENABLED="true"
export REHEALTH_HARDWARE_DB_URL="jdbc:postgresql://127.0.0.1:5432/rehealth_hardware"
export REHEALTH_HARDWARE_DB_USERNAME="rehealth_hardware"
export REHEALTH_HARDWARE_DB_PASSWORD_FILE="${HARDWARE_PASSWORD_FILE}"
export REHEALTH_IDENTITY_ENABLED="true"
export REHEALTH_IDENTITY_BASE_URL="http://127.0.0.1:8080/jeecg-boot/rehealth/internal/v1/identity"
export REHEALTH_IDENTITY_READINESS_URL="http://127.0.0.1:8080/jeecg-boot/rehealth/mobile/health"
export REHEALTH_KAFKA_BOOTSTRAP_SERVERS="127.0.0.1:29092"
export REHEALTH_KAFKA_PUBLISHER_ENABLED="true"
export REHEALTH_KAFKA_SECURITY_PROTOCOL="PLAINTEXT"
export MANAGEMENT_ENDPOINT_HEALTH_SHOW_DETAILS="always"
export SERVER_PORT="${DEVICE_SERVICE_PORT}"

DEVICE_JAR="${REPO_ROOT}/backend/device-service/target/device-service.jar"
require_file "${DEVICE_JAR}"

start_managed_process \
  "device-service" \
  "$(dirname "${DEVICE_JAR}")" \
  "${DEVICE_SERVICE_PORT}" \
  "${JAVA_BIN}" -Xms256m -Xmx768m -jar "${DEVICE_JAR}"

echo "Local application processes started. Logs and PID files are under .local-runtime."

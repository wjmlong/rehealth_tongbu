#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_EXAMPLE="${SCRIPT_DIR}/.env.example"
ENV_FILE="${SCRIPT_DIR}/.env"
SECRETS_DIR="${SCRIPT_DIR}/secrets"

if [[ ! -f "${ENV_EXAMPLE}" ]]; then
  echo "[ERROR] Missing ${ENV_EXAMPLE}" >&2
  exit 1
fi

if ! command -v openssl >/dev/null 2>&1; then
  echo "[ERROR] openssl is required to generate local secrets." >&2
  exit 1
fi

if [[ ! -f "${ENV_FILE}" ]]; then
  cp "${ENV_EXAMPLE}" "${ENV_FILE}"
  chmod 600 "${ENV_FILE}"
  echo "[CREATED] ${ENV_FILE} (copied from .env.example)"
else
  echo "[EXISTS]  ${ENV_FILE} (preserved)"
fi

mkdir -p "${SECRETS_DIR}"
chmod 700 "${SECRETS_DIR}"

LOCAL_SECRETS=(
  "software_db_password"
  "software_db_root_password"
  "hardware_db_password"
  "redis_password"
  "internal_service_credential"
  "grafana_admin_password"
  "nacos_auth_token"
  "nacos_identity_key"
  "nacos_identity_value"
)

EXTERNAL_SECRETS=(
  "provider_credential"
  "vision_provider_credential"
  "aliyun_sms_access_key_id"
  "aliyun_sms_access_key_secret"
  "kafka_sasl_jaas_config"
  "kafka_truststore.p12"
  "kafka_truststore_password"
  "model_artifact_public_key.pem"
)

generated_count=0
preserved_local_count=0

for name in "${LOCAL_SECRETS[@]}"; do
  target="${SECRETS_DIR}/${name}"
  if [[ ! -s "${target}" ]]; then
    (
      umask 077
      openssl rand -hex 24 > "${target}"
    )
    chmod 600 "${target}"
    echo "[GENERATED] secrets/${name} (mode 600)"
    generated_count=$((generated_count + 1))
  else
    chmod 600 "${target}"
    echo "[EXISTS]    secrets/${name} (non-empty, preserved)"
    preserved_local_count=$((preserved_local_count + 1))
  fi
done

empty_placeholders=()
configured_external=()

for name in "${EXTERNAL_SECRETS[@]}"; do
  target="${SECRETS_DIR}/${name}"
  if [[ ! -e "${target}" ]]; then
    (
      umask 077
      : > "${target}"
    )
    chmod 600 "${target}"
    echo "[CREATED]   secrets/${name} (empty 0600 placeholder)"
  else
    chmod 600 "${target}"
  fi
  if [[ -s "${target}" ]]; then
    configured_external+=("${name}")
  else
    empty_placeholders+=("${name}")
  fi
done

echo ""
echo "=== Secrets Summary ==="
echo "Local generated: ${generated_count}, local preserved: ${preserved_local_count}"
if [[ ${#configured_external[@]} -gt 0 ]]; then
  echo "Configured external/TLS secrets: ${configured_external[*]}"
else
  echo "Configured external/TLS secrets: (none)"
fi
if [[ ${#empty_placeholders[@]} -gt 0 ]]; then
  echo "Empty optional/external placeholders (fill as needed, e.g. DeepSeek key in secrets/provider_credential):"
  for name in "${empty_placeholders[@]}"; do
    echo "  - secrets/${name}"
  done
fi

echo ""
echo "=== Toolchain Check ==="

missing_tools=0

if command -v docker >/dev/null 2>&1; then
  if docker compose version >/dev/null 2>&1; then
    echo "[OK] docker & docker compose: $(docker --version)"
  else
    echo "[WARN] docker found ($(command -v docker)), but 'docker compose' plugin is unavailable."
    missing_tools=$((missing_tools + 1))
  fi
else
  echo "[MISSING] docker (install Docker Desktop or OrbStack for macOS)"
  missing_tools=$((missing_tools + 1))
fi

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

JAVA_BIN="$(resolve_java_bin || true)"
if [[ -n "${JAVA_BIN}" ]]; then
  java_ver_raw="$("${JAVA_BIN}" -version 2>&1 | head -n 1 || true)"
  java_major="$(printf '%s' "${java_ver_raw}" | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p')"
  if [[ -n "${java_major}" && "${java_major}" -ge 17 ]]; then
    echo "[OK] java (>=17): ${JAVA_BIN} (${java_ver_raw})"
  else
    echo "[WARN] java found at ${JAVA_BIN}, but major version >= 17 is required (${java_ver_raw})"
    missing_tools=$((missing_tools + 1))
  fi
else
  echo "[MISSING] java >= 17 (e.g. brew install openjdk@17)"
  missing_tools=$((missing_tools + 1))
fi

if command -v mvn >/dev/null 2>&1; then
  echo "[OK] mvn: $(mvn -version 2>/dev/null | head -n 1 || command -v mvn)"
else
  echo "[MISSING] mvn (e.g. brew install maven)"
  missing_tools=$((missing_tools + 1))
fi

if command -v python3 >/dev/null 2>&1; then
  echo "[OK] python3: $(python3 --version 2>&1)"
else
  echo "[MISSING] python3 (e.g. brew install python@3.11)"
  missing_tools=$((missing_tools + 1))
fi

if command -v lsof >/dev/null 2>&1; then
  echo "[OK] lsof: $(command -v lsof)"
else
  echo "[MISSING] lsof"
  missing_tools=$((missing_tools + 1))
fi

if [[ ${missing_tools} -gt 0 ]]; then
  echo ""
  echo "[WARN] ${missing_tools} prerequisite tool check(s) need attention before full build/launch."
fi

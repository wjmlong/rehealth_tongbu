#!/usr/bin/env bash
set -euo pipefail

SKIP_QA_SEED=false

while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-qa-seed)
      SKIP_QA_SEED=true
      shift
      ;;
    -h|--help)
      cat <<'EOF'
Usage: backend/deploy/rehealth/init-mac-databases.sh [--skip-qa-seed]

Initializes fresh local Docker software-db (MySQL 8.4) and checks hardware-db (TimescaleDB):
  1. Waits for Compose services software-db and hardware-db to be healthy.
  2. Imports sql/mysql/01_schema.sql and sql/mysql/03_init_data.sql when base tables are missing.
  3. Unless --skip-qa-seed is passed, imports sql/mysql/04_test_data.sql and sql/mysql/05_testdata_qa.sql.
  4. Idempotently applies post-2026-08-19 software migrations V20260821_1..V20260828_1 and
     hardware/mysql/V2__add_sleep_total_minutes.sql.
EOF
      exit 0
      ;;
    *)
      echo "[ERROR] Unknown argument: $1" >&2
      exit 1
      ;;
  esac
done

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../../.." && pwd)"
SECRETS_DIR="${SCRIPT_DIR}/secrets"
ENV_FILE="${SCRIPT_DIR}/.env"
SQL_MYSQL_DIR="${REPO_ROOT}/sql/mysql"
SW_MIGRATION_DIR="${REPO_ROOT}/backend/jeecg-boot/jeecg-boot-module/jeecg-module-rehealth/src/main/resources/db/software/mysql"
HW_MIGRATION_FILE="${REPO_ROOT}/backend/jeecg-boot/jeecg-boot-module/jeecg-module-rehealth/src/main/resources/db/hardware/mysql/V2__add_sleep_total_minutes.sql"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "[ERROR] Missing ${ENV_FILE}. Run backend/deploy/rehealth/bootstrap-mac-env.sh first." >&2
  exit 1
fi

read_secret_file() {
  local name="$1"
  local file="${SECRETS_DIR}/${name}"
  if [[ ! -s "${file}" ]]; then
    echo "[ERROR] Missing or empty secret file: ${file}" >&2
    exit 1
  fi
  tr -d '\r\n' < "${file}"
}

SOFTWARE_DB_PASSWORD="$(read_secret_file software_db_password)"
HARDWARE_DB_PASSWORD="$(read_secret_file hardware_db_password)"

compose() {
  docker compose \
    --env-file "${ENV_FILE}" \
    -f "${SCRIPT_DIR}/docker-compose.yml" \
    -f "${SCRIPT_DIR}/docker-compose.local-infra.yml" \
    --profile development \
    "$@"
}

SOFTWARE_CONTAINER="$(compose ps -q software-db || true)"
HARDWARE_CONTAINER="$(compose ps -q hardware-db || true)"

if [[ -z "${SOFTWARE_CONTAINER}" ]]; then
  echo "[ERROR] software-db container is not running. Start local infra first." >&2
  exit 1
fi
if [[ -z "${HARDWARE_CONTAINER}" ]]; then
  echo "[ERROR] hardware-db container is not running. Start local infra first." >&2
  exit 1
fi

echo "Waiting for software-db (${SOFTWARE_CONTAINER})..."
for attempt in $(seq 1 60); do
  if docker exec -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" "${SOFTWARE_CONTAINER}" \
    mysqladmin ping -h 127.0.0.1 -u rehealth_software --silent >/dev/null 2>&1; then
    break
  fi
  if [[ "${attempt}" -eq 60 ]]; then
    echo "[ERROR] Timed out waiting for software-db health." >&2
    exit 1
  fi
  sleep 2
done
echo "[OK] software-db is ready."

echo "Waiting for hardware-db (${HARDWARE_CONTAINER})..."
for attempt in $(seq 1 60); do
  if docker exec -e PGPASSWORD="${HARDWARE_DB_PASSWORD}" "${HARDWARE_CONTAINER}" \
    pg_isready -U rehealth_hardware -d rehealth_hardware >/dev/null 2>&1; then
    break
  fi
  if [[ "${attempt}" -eq 60 ]]; then
    echo "[ERROR] Timed out waiting for hardware-db health." >&2
    exit 1
  fi
  sleep 2
done
echo "[OK] hardware-db is ready."

mysql_scalar() {
  local query="$1"
  docker exec -i -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" "${SOFTWARE_CONTAINER}" \
    mysql --default-character-set=utf8mb4 -N -B -u rehealth_software rehealth_software -e "${query}"
}

mysql_exec_file() {
  local file="$1"
  if [[ ! -f "${file}" ]]; then
    echo "[ERROR] SQL file not found: ${file}" >&2
    exit 1
  fi
  docker exec -i -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" "${SOFTWARE_CONTAINER}" \
    mysql --default-character-set=utf8mb4 -u rehealth_software rehealth_software < "${file}"
}

base_table_count="$(mysql_scalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('sys_user', 'rehealth_patient_profile');")"

if [[ "${base_table_count}" -lt 2 ]]; then
  echo "Base tables missing in rehealth_software; importing 01_schema.sql and 03_init_data.sql..."
  mysql_exec_file "${SQL_MYSQL_DIR}/01_schema.sql"
  mysql_exec_file "${SQL_MYSQL_DIR}/03_init_data.sql"
  echo "[OK] Imported 01_schema.sql and 03_init_data.sql."
else
  echo "[SKIP] Base tables sys_user and rehealth_patient_profile already exist."
fi

if [[ "${SKIP_QA_SEED}" == "false" ]]; then
  qa_seed_count="$(mysql_scalar "SELECT COUNT(*) FROM sys_user WHERE username = 'local_insurance_manager_01';")"
  if [[ "${qa_seed_count}" -eq 0 ]]; then
    echo "Importing QA seeds (04_test_data.sql and 05_testdata_qa.sql)..."
    mysql_exec_file "${SQL_MYSQL_DIR}/04_test_data.sql"
    mysql_exec_file "${SQL_MYSQL_DIR}/05_testdata_qa.sql"
    echo "[OK] Imported 04_test_data.sql and 05_testdata_qa.sql (QA accounts password: 123456)."
  else
    echo "[SKIP] QA seed user local_insurance_manager_01 already present."
  fi
else
  echo "[SKIP] --skip-qa-seed enabled; skipping 04_test_data.sql and 05_testdata_qa.sql."
fi

has_migration() {
  local version="$1"
  local cnt
  cnt="$(mysql_scalar "SELECT COUNT(*) FROM rehealth_schema_migration WHERE version = '${version}';")"
  [[ "${cnt}" -gt 0 ]]
}

apply_sw_migration() {
  local version="$1"
  local filename="$2"
  local filepath="${SW_MIGRATION_DIR}/${filename}"

  if has_migration "${version}"; then
    echo "[SKIP] ${version} (${filename}) already recorded."
    return 0
  fi

  # Guard migrations whose DDL is not IF NOT EXISTS or that lack a migration row insert.
  case "${version}" in
    software-V20260822.1)
      local tbl_exists
      tbl_exists="$(mysql_scalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_viomi_measurement_plan';")"
      if [[ "${tbl_exists}" -eq 0 ]]; then
        echo "Applying ${filename}..."
        mysql_exec_file "${filepath}"
      else
        echo "[SKIP] Table rehealth_viomi_measurement_plan already exists; recording ${version}."
      fi
      mysql_scalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('${version}');"
      echo "[OK] ${version}"
      return 0
      ;;
    software-V20260825.3)
      local col_exists
      col_exists="$(mysql_scalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_insurance_policy' AND COLUMN_NAME = 'default_plan_id';")"
      if [[ "${col_exists}" -gt 0 ]]; then
        echo "[SKIP] Column default_plan_id already exists; recording ${version}."
        mysql_scalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('${version}');"
        return 0
      fi
      ;;
    software-V20260826.3)
      local col_exists
      col_exists="$(mysql_scalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_insurance_policy' AND COLUMN_NAME = 'assigned_at';")"
      if [[ "${col_exists}" -gt 0 ]]; then
        echo "[SKIP] Column assigned_at already exists; recording ${version}."
        mysql_scalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('${version}');"
        return 0
      fi
      ;;
  esac

  echo "Applying ${filename}..."
  mysql_exec_file "${filepath}"
  echo "[OK] ${version}"
}

SOFTWARE_MIGRATIONS=(
  "software-V20260821.1:V20260821_1__add_password_management.sql"
  "software-V20260822.1:V20260822_1__create_viomi_measurement_plan.sql"
  "software-V20260825.1:V20260825_1__create_insurance_assignment_relations.sql"
  "software-V20260825.2:V20260825_2__migrate_legacy_assignment_relations.sql"
  "software-V20260825.3:V20260825_3__add_policy_default_plan.sql"
  "software-V20260825.4:V20260825_4__create_plan_catalog.sql"
  "software-V20260826.1:V20260826_1__grant_policy_import_to_manager.sql"
  "software-V20260826.2:V20260826_2__grant_policy_import_to_org_admin.sql"
  "software-V20260826.3:V20260826_3__make_policy_assignable.sql"
  "software-V20260826.4:V20260826_4__create_policy_user_links.sql"
  "software-V20260826.5:V20260826_5__create_employee_qr_and_scan_session.sql"
  "software-V20260827.1:V20260827_1__schema_hardening_collations_pks_and_third_role.sql"
  "software-V20260828.1:V20260828_1__insurance_assignment_invite_code.sql"
)

for entry in "${SOFTWARE_MIGRATIONS[@]}"; do
  ver="${entry%%:*}"
  file="${entry#*:}"
  apply_sw_migration "${ver}" "${file}"
done

sleep_col_count="$(mysql_scalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'hardware_sleep_session' AND COLUMN_NAME = 'total_sleep_minutes';")"
if [[ "${sleep_col_count}" -eq 0 ]]; then
  echo "Applying hardware/mysql/V2__add_sleep_total_minutes.sql to hardware_sleep_session..."
  mysql_exec_file "${HW_MIGRATION_FILE}"
  echo "[OK] Applied hardware/mysql/V2__add_sleep_total_minutes.sql."
else
  echo "[SKIP] hardware_sleep_session.total_sleep_minutes already exists."
fi

echo ""
echo "=== Database Initialization Complete ==="
echo "MySQL (rehealth_software): schema, init data, post-0819 migrations (V20260821_1..V20260828_1), and hardware V2 are ready."
echo "TimescaleDB (rehealth_hardware): docker-entrypoint runs backend/deploy/rehealth/timescale/init.sql on fresh volume, and device-service automatically runs Flyway V1..V5 (including V5__add_sleep_total_minutes.sql) on boot."

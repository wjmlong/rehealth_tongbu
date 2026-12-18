#!/usr/bin/env bash
set -euo pipefail

SKIP_QA_SEED=false
if [[ "${1:-}" == "--skip-qa-seed" ]]; then
  SKIP_QA_SEED=true
fi

APP_DIR="/home/lab/apps/rehealth"
SECRETS_DIR="/home/lab/data/rehealth/secrets"
SQL_MYSQL_DIR="${APP_DIR}/sql/mysql"
SW_MIGRATION_DIR="${APP_DIR}/db-migrations/software/mysql"
HW_MIGRATION_FILE="${APP_DIR}/db-migrations/hardware/mysql/V2__add_sleep_total_minutes.sql"

SOFTWARE_DB_PASSWORD="$(tr -d '\r\n' < "${SECRETS_DIR}/software_db_password")"
HARDWARE_DB_PASSWORD="$(tr -d '\r\n' < "${SECRETS_DIR}/hardware_db_password")"

echo "Waiting for rehealth-software-db..."
for i in $(seq 1 60); do
  if docker exec -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" rehealth-software-db \
    mysqladmin ping -h 127.0.0.1 -u rehealth_software --silent >/dev/null 2>&1; then
    break
  fi
  if [[ "$i" -eq 60 ]]; then echo "[ERROR] MySQL timeout" >&2; exit 1; fi
  sleep 2
done
echo "[OK] rehealth-software-db ready."

echo "Waiting for rehealth-hardware-db..."
for i in $(seq 1 60); do
  if docker exec -e PGPASSWORD="${HARDWARE_DB_PASSWORD}" rehealth-hardware-db \
    pg_isready -U rehealth_hardware -d rehealth_hardware >/dev/null 2>&1; then
    break
  fi
  if [[ "$i" -eq 60 ]]; then echo "[ERROR] TimescaleDB timeout" >&2; exit 1; fi
  sleep 2
done
echo "[OK] rehealth-hardware-db ready."

mysql_scalar() {
  docker exec -i -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" rehealth-software-db \
    mysql --default-character-set=utf8mb4 -N -B -u rehealth_software rehealth_software -e "$1"
}

mysql_exec_file() {
  docker exec -i -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" rehealth-software-db \
    mysql --default-character-set=utf8mb4 -u rehealth_software rehealth_software < "$1"
}

base_cnt="$(mysql_scalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('sys_user', 'rehealth_patient_profile');")"
if [[ "${base_cnt}" -lt 2 ]]; then
  echo "Importing 01_schema.sql and 03_init_data.sql..."
  mysql_exec_file "${SQL_MYSQL_DIR}/01_schema.sql"
  mysql_exec_file "${SQL_MYSQL_DIR}/03_init_data.sql"
  echo "[OK] Base schema and init data imported."
else
  echo "[SKIP] Base tables already exist."
fi

if [[ "${SKIP_QA_SEED}" == "false" ]]; then
  qa_cnt="$(mysql_scalar "SELECT COUNT(*) FROM sys_user WHERE username = 'local_insurance_manager_01';")"
  if [[ "${qa_cnt}" -eq 0 ]]; then
    echo "Importing 04_test_data.sql and 05_testdata_qa.sql..."
    mysql_exec_file "${SQL_MYSQL_DIR}/04_test_data.sql"
    mysql_exec_file "${SQL_MYSQL_DIR}/05_testdata_qa.sql"
    echo "[OK] QA seeds imported."
  else
    echo "[SKIP] QA seed users already present."
  fi
fi

has_migration() {
  local cnt
  cnt="$(mysql_scalar "SELECT COUNT(*) FROM rehealth_schema_migration WHERE version = '$1';")"
  [[ "${cnt}" -gt 0 ]]
}

apply_sw_migration() {
  local ver="$1"
  local fn="$2"
  local fp="${SW_MIGRATION_DIR}/${fn}"
  if has_migration "${ver}"; then
    echo "[SKIP] ${ver}"
    return 0
  fi
  case "${ver}" in
    software-V20260822.1)
      if [[ "$(mysql_scalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_viomi_measurement_plan';")" -eq 0 ]]; then
        mysql_exec_file "${fp}"
      fi
      mysql_scalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('${ver}');"
      echo "[OK] ${ver}"
      return 0
      ;;
    software-V20260825.3)
      if [[ "$(mysql_scalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_insurance_policy' AND COLUMN_NAME = 'default_plan_id';")" -gt 0 ]]; then
        mysql_scalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('${ver}');"
        echo "[OK] ${ver} (already present)"
        return 0
      fi
      ;;
    software-V20260826.3)
      if [[ "$(mysql_scalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_insurance_policy' AND COLUMN_NAME = 'assigned_at';")" -gt 0 ]]; then
        mysql_scalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('${ver}');"
        echo "[OK] ${ver} (already present)"
        return 0
      fi
      ;;
  esac
  echo "Applying ${fn}..."
  mysql_exec_file "${fp}"
  echo "[OK] ${ver}"
}

MIGRATIONS=(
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

for entry in "${MIGRATIONS[@]}"; do
  apply_sw_migration "${entry%%:*}" "${entry#*:}"
done

if [[ "$(mysql_scalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'hardware_sleep_session' AND COLUMN_NAME = 'total_sleep_minutes';")" -eq 0 ]]; then
  echo "Applying hardware/mysql/V2__add_sleep_total_minutes.sql..."
  mysql_exec_file "${HW_MIGRATION_FILE}"
  echo "[OK] Applied hardware V2."
else
  echo "[SKIP] hardware_sleep_session.total_sleep_minutes already exists."
fi

echo "=== MySQL tables & migration count ==="
mysql_scalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE();"
mysql_scalar "SELECT version FROM rehealth_schema_migration ORDER BY version DESC LIMIT 5;"

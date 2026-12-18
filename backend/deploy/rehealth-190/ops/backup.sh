#!/usr/bin/env bash
set -euo pipefail

BACKUP_ROOT="/home/lab/data/rehealth/backups"
SECRETS_DIR="/home/lab/data/rehealth/secrets"
TS="$(date +%Y%m%d-%H%M%S)"
DEST="${BACKUP_ROOT}/${TS}"
RETENTION_DAYS=14

mkdir -p "${DEST}"
chmod 700 "${BACKUP_ROOT}" "${DEST}"

SOFTWARE_DB_PASSWORD="$(tr -d '\r\n' < "${SECRETS_DIR}/software_db_password")"
HARDWARE_DB_PASSWORD="$(tr -d '\r\n' < "${SECRETS_DIR}/hardware_db_password")"

echo "[$(date -Iseconds)] Dumping MySQL rehealth_software..."
docker exec -e MYSQL_PWD="${SOFTWARE_DB_PASSWORD}" rehealth-software-db \
  mysqldump --no-tablespaces --single-transaction --routines --triggers --hex-blob -u rehealth_software rehealth_software \
  | gzip -9 > "${DEST}/rehealth_software.sql.gz"

echo "[$(date -Iseconds)] Dumping TimescaleDB rehealth_hardware..."
docker exec -e PGPASSWORD="${HARDWARE_DB_PASSWORD}" rehealth-hardware-db \
  pg_dump -U rehealth_hardware -d rehealth_hardware --format=custom \
  > "${DEST}/rehealth_hardware.pgdump"

(cd "${DEST}" && sha256sum rehealth_software.sql.gz rehealth_hardware.pgdump > SHA256SUMS.txt)
chmod 600 "${DEST}"/*

echo "[$(date -Iseconds)] Pruning backups older than ${RETENTION_DAYS} days..."
find "${BACKUP_ROOT}" -mindepth 1 -maxdepth 1 -type d -mtime "+${RETENTION_DAYS}" -exec rm -rf {} +

echo "[$(date -Iseconds)] Backup complete: ${DEST}"
ls -lh "${DEST}"

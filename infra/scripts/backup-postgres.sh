#!/usr/bin/env bash
set -euo pipefail

# Nightly PostgreSQL & uploads backup for DipXinh VPS pilot.
# Example crontab (02:30 every night):
#   30 2 * * * /opt/dipxinh/infra/scripts/backup-postgres.sh >> /var/log/dipxinh-backup.log 2>&1

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${REPO_ROOT}/infra/docker/compose.prod.yaml}"
ENV_FILE="${ENV_FILE:-${REPO_ROOT}/infra/docker/.env.prod}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/dipxinh}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "[ERROR] Missing env file: ${ENV_FILE}" >&2
  exit 1
fi

# Safely parse KEY=VALUE lines without executing arbitrary shell code
while IFS= read -r line || [[ -n "${line}" ]]; do
  [[ -z "${line}" || "${line}" =~ ^[[:space:]]*# ]] && continue
  if [[ "${line}" =~ ^([A-Za-z_][A-Za-z0-9_]*)=(.*)$ ]]; then
    key="${BASH_REMATCH[1]}"
    val="${BASH_REMATCH[2]}"
    val="${val%\"}"
    val="${val#\"}"
    val="${val%\'}"
    val="${val#\'}"
    export "${key}=${val}"
  fi
done < "${ENV_FILE}"

: "${POSTGRES_DB:?POSTGRES_DB is required in ${ENV_FILE}}"
: "${POSTGRES_USER:?POSTGRES_USER is required in ${ENV_FILE}}"

mkdir -p "${BACKUP_DIR}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
TARGET_FILE="${BACKUP_DIR}/${POSTGRES_DB}_${TIMESTAMP}.sql.gz"
TMP_FILE="${TARGET_FILE}.tmp"
UPLOADS_FILE="${BACKUP_DIR}/uploads_${TIMESTAMP}.tar.gz"
UPLOADS_TMP="${UPLOADS_FILE}.tmp"

cleanup() {
  rm -f "${TMP_FILE}" "${UPLOADS_TMP}"
}
trap cleanup EXIT

echo "[INFO] Starting PostgreSQL backup to ${TARGET_FILE}..."
docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" exec -T postgres \
  pg_dump -U "${POSTGRES_USER}" -d "${POSTGRES_DB}" --no-owner --no-acl | gzip -9 > "${TMP_FILE}"

if [[ ! -s "${TMP_FILE}" ]] || ! gzip -t "${TMP_FILE}"; then
  echo "[ERROR] Backup verification failed: ${TMP_FILE}" >&2
  exit 1
fi
mv -f "${TMP_FILE}" "${TARGET_FILE}"
echo "[INFO] PostgreSQL backup completed: $(du -h "${TARGET_FILE}" | cut -f1)"

echo "[INFO] Backing up uploaded media volume to ${UPLOADS_FILE}..."
if docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" exec -T backend \
  tar -czf - -C /app/uploads . > "${UPLOADS_TMP}" 2>/dev/null && [[ -s "${UPLOADS_TMP}" ]]; then
  gzip -t "${UPLOADS_TMP}"
  mv -f "${UPLOADS_TMP}" "${UPLOADS_FILE}"
  echo "[INFO] Media backup completed: $(du -h "${UPLOADS_FILE}" | cut -f1)"
else
  rm -f "${UPLOADS_TMP}"
  echo "[WARN] Skipped media backup (backend container unavailable or /app/uploads empty)."
fi

find "${BACKUP_DIR}" -type f \( -name "${POSTGRES_DB}_*.sql.gz" -o -name "uploads_*.tar.gz" \) -mtime +"${RETENTION_DAYS}" -delete
echo "[INFO] Pruned backups older than ${RETENTION_DAYS} days."

#!/usr/bin/env bash
# FA-WSRS MySQL 每日备份（M14.4）
# crontab 示例（每日 03:30）：30 3 * * * /opt/fawrs/backup.sh >> /opt/fawrs/backup/backup.log 2>&1
set -euo pipefail

BACKUP_DIR="${FAWRS_BACKUP_DIR:-/opt/fawrs/backup}"
DB_NAME="${FAWRS_DB_NAME:-fawrs}"
DB_HOST="${FAWRS_DB_HOST:-127.0.0.1}"
DB_PORT="${FAWRS_DB_PORT:-3306}"
DB_USER="${FAWRS_DB_USER:-fawrs}"
DB_PASS="${FAWRS_DB_PASS:-}"
KEEP_DAYS="${FAWRS_BACKUP_KEEP_DAYS:-30}"
MYSQLDUMP="${MYSQLDUMP_BIN:-mysqldump}"

if [ -z "$DB_PASS" ]; then
  echo "[backup] FAWRS_DB_PASS 未设置" >&2
  exit 1
fi

mkdir -p "$BACKUP_DIR"
STAMP="$(date +%Y%m%d_%H%M%S)"
FILE="$BACKUP_DIR/${DB_NAME}-${STAMP}.sql.gz"
TMP_FILE="${FILE}.tmp"

echo "[backup] $(date '+%F %T') 开始备份 $DB_NAME -> $FILE"
# mysqldump 8 客户端连 5.7 服务端时需加 --column-statistics=0（5.7 客户端不认识该参数，勿加）
EXTRA_OPTS="${FAWRS_DUMP_EXTRA_OPTS:-}"
"$MYSQLDUMP" -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p"$DB_PASS" \
  --single-transaction --routines --triggers --default-character-set=utf8mb4 \
  --set-gtid-purged=OFF $EXTRA_OPTS \
  "$DB_NAME" | gzip > "$TMP_FILE"
mv "$TMP_FILE" "$FILE"
echo "[backup] 完成 $(du -h "$FILE" | awk '{print $1}')"

# 清理过期备份
find "$BACKUP_DIR" -name "${DB_NAME}-*.sql.gz" -mtime "+$KEEP_DAYS" -delete
echo "[backup] 已清理 ${KEEP_DAYS} 天前备份；当前保留 $(find "$BACKUP_DIR" -name "${DB_NAME}-*.sql.gz" | wc -l | tr -d ' ') 份"

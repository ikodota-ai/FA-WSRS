#!/usr/bin/env bash
# 生成 OEM 空库初始化种子：ry_vue_5.X.sql + fawrs/V*.sql(按版本序) + oem_clean.sql → mysqldump
# 输出 server/script/sql/fawrs/fawrs-oem-seed.sql（生成物，请勿手改；改迁移或 oem_clean.sql 后重跑本脚本）
# 用法: deploy/gen-oem-seed.sh   环境变量覆盖: MYSQL_BIN MYSQL_HOST MYSQL_USER MYSQL_PASS BUILD_SCHEMA MAX_VERSION
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MYSQL_BIN="${MYSQL_BIN:-$(command -v mysqldump >/dev/null 2>&1 && command -v mysqldump || echo /usr/local/mysql/bin/mysqldump)}"
MYSQL="${MYSQL:-$(dirname "$MYSQL_BIN")/mysql}"
MYSQLDUMP="${MYSQLDUMP:-$(dirname "$MYSQL_BIN")/mysqldump}"
MYSQL_HOST="${MYSQL_HOST:-localhost}"
MYSQL_USER="${MYSQL_USER:-root}"
MYSQL_PASS="${MYSQL_PASS:-133301}"
SCHEMA="${BUILD_SCHEMA:-fawrs_oem_build}"
OUT="$ROOT/server/script/sql/fawrs/fawrs-oem-seed.sql"
MAX_VERSION="${MAX_VERSION:-99}"

CONN=(--default-character-set=utf8mb4 -h"$MYSQL_HOST" -u"$MYSQL_USER" -p"$MYSQL_PASS")

echo "[oem-seed] 重建临时库 $SCHEMA"
"$MYSQL" "${CONN[@]}" -e "drop database if exists $SCHEMA; create database $SCHEMA default character set utf8mb4 collate utf8mb4_general_ci;"

echo "[oem-seed] 导入框架 SQL"
"$MYSQL" "${CONN[@]}" "$SCHEMA" < "$ROOT/server/script/sql/ry_vue_5.X.sql"

echo "[oem-seed] 导入业务迁移 V*.sql（版本序）"
last_version=0
for i in $(seq 1 "$MAX_VERSION"); do
  f="$(ls "$ROOT"/server/script/sql/fawrs/V${i}__*.sql 2>/dev/null | head -1 || true)"
  [ -z "$f" ] && [ "$i" -gt 1 ] && break
  [ -z "$f" ] && continue
  echo "  -> $(basename "$f")"
  "$MYSQL" "${CONN[@]}" "$SCHEMA" < "$f"
  last_version="$i"
done

echo "[oem-seed] 执行 oem_clean.sql 裁剪"
"$MYSQL" "${CONN[@]}" "$SCHEMA" < "$ROOT/server/script/sql/fawrs/oem_clean.sql"

echo "[oem-seed] 导出 $OUT"
{
  echo "-- FA-WSRS OEM 空库初始化种子（由 deploy/gen-oem-seed.sh 生成于 $(date '+%Y-%m-%d %H:%M:%S')，请勿手改）"
  echo "-- 组成: ry_vue_5.X.sql + fawrs/V1-V${last_version}.sql + oem_clean.sql；不含任何演示数据"
  echo "-- 用法: mysql --default-character-set=utf8mb4 -u<user> -p <新建空库名> < 本文件"
  "$MYSQLDUMP" "${CONN[@]}" --no-tablespaces --single-transaction --skip-add-locks --compact "$SCHEMA"
} > "$OUT"

[ "${KEEP_BUILD:-0}" = "1" ] || "$MYSQL" "${CONN[@]}" -e "drop database $SCHEMA;"
echo "[oem-seed] 完成（临时库 $SCHEMA $([ "${KEEP_BUILD:-0}" = "1" ] && echo 保留 || echo 已清理)）"

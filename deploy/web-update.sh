#!/usr/bin/env bash
set -euo pipefail

PKG_DIR="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)}"
FAWRS_HOME="${FAWRS_HOME:-/opt/fawrs}"
LIVE_DIR="$FAWRS_HOME/admin/dist"

if [[ ! -f "$PKG_DIR/admin-dist/index.html" ]]; then
  echo "发布包无效：$PKG_DIR/admin-dist/index.html 不存在。" >&2
  exit 1
fi

if [[ ! -d "$LIVE_DIR" ]]; then
  echo "现有 Admin 目录不存在：$LIVE_DIR" >&2
  exit 1
fi

TS="$(date +%Y%m%d-%H%M%S)-$$"
BACKUP_DIR="$FAWRS_HOME/backups/$TS"
mkdir -p "$BACKUP_DIR" "$FAWRS_HOME/admin"

STAGING_DIR="$(mktemp -d "$FAWRS_HOME/admin/.dist-new.XXXXXX")"
echo "[1/3] 复制新 Admin 到临时目录"
cp -a "$PKG_DIR/admin-dist/." "$STAGING_DIR/"
if [[ -d "$LIVE_DIR/assets" ]]; then
  mkdir -p "$STAGING_DIR/assets"
  cp -an "$LIVE_DIR/assets/." "$STAGING_DIR/assets/" 2>/dev/null || true
fi

OWNER="$(stat -c '%U:%G' "$LIVE_DIR" 2>/dev/null || true)"
if [[ -z "$OWNER" ]] && id www >/dev/null 2>&1; then
  OWNER="www:www"
fi
if [[ "$(id -u)" -eq 0 && -n "$OWNER" ]]; then
  chown -R "$OWNER" "$STAGING_DIR"
fi

echo "[2/3] 备份旧 Admin 到 $BACKUP_DIR/admin-dist"
mv "$LIVE_DIR" "$BACKUP_DIR/admin-dist"
mv "$STAGING_DIR" "$LIVE_DIR"

echo "[3/3] 更新完成"
echo "备份目录：$BACKUP_DIR"
echo "未重启后端，未修改 .env，未执行 SQL。"
echo "请强制刷新浏览器并重新登录，以重新加载动态菜单。"

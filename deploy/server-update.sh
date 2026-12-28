#!/usr/bin/env bash
set -euo pipefail

PKG_DIR="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)}"
FAWRS_HOME="${FAWRS_HOME:-/opt/fawrs}"
SERVICE_NAME="${FAWRS_SERVICE:-fawrs-server}"
SYSTEMCTL_BIN="${FAWRS_SYSTEMCTL:-systemctl}"
CURL_BIN="${FAWRS_CURL:-curl}"
HEALTH_URL="${FAWRS_HEALTH_URL:-http://127.0.0.1:8081/}"
HEALTH_ATTEMPTS="${FAWRS_HEALTH_ATTEMPTS:-45}"

if [[ ! -f "$PKG_DIR/ruoyi-admin.jar" ]]; then
  echo "发布包无效：$PKG_DIR/ruoyi-admin.jar 不存在。" >&2
  echo "用法：bash deploy.sh [发布包目录]" >&2
  exit 1
fi

TS="$(date +%Y%m%d-%H%M%S)-$$"
BACKUP_DIR="$FAWRS_HOME/backups/$TS"
mkdir -p "$FAWRS_HOME/server" "$BACKUP_DIR"

echo "[1/4] 备份当前后端到 $BACKUP_DIR"
if [[ -f "$FAWRS_HOME/server/ruoyi-admin.jar" ]]; then
  cp -a "$FAWRS_HOME/server/ruoyi-admin.jar" "$BACKUP_DIR/ruoyi-admin.jar"
fi

echo "[2/4] 更新后端"
cp "$PKG_DIR/ruoyi-admin.jar" "$FAWRS_HOME/server/ruoyi-admin.jar.new"
chmod 0644 "$FAWRS_HOME/server/ruoyi-admin.jar.new"
mv -f "$FAWRS_HOME/server/ruoyi-admin.jar.new" "$FAWRS_HOME/server/ruoyi-admin.jar"

deploy_web() {
  local component="$1"
  local source_dir="$2"
  local live_dir="$3"

  if [[ ! -d "$source_dir" ]]; then
    echo "      跳过 $component：发布包中没有对应目录"
    return 0
  fi

  local owner="${FAWRS_WEB_OWNER:-}"
  if [[ -z "$owner" && -d "$live_dir" ]]; then
    owner="$(stat -c '%U:%G' "$live_dir" 2>/dev/null || true)"
  fi
  if [[ -z "$owner" ]] && id www >/dev/null 2>&1; then
    owner="www:www"
  fi

  local staging_dir="${live_dir}.new"
  rm -rf "$staging_dir"
  mkdir -p "$staging_dir"
  cp -a "$source_dir/." "$staging_dir/"
  if [[ -d "$live_dir/assets" ]]; then
    mkdir -p "$staging_dir/assets"
    cp -an "$live_dir/assets/." "$staging_dir/assets/"
  fi
  if [[ "$(id -u)" -eq 0 && -n "$owner" ]]; then
    chown -R "$owner" "$staging_dir"
  fi

  if [[ -d "$live_dir" ]]; then
    mv "$live_dir" "$BACKUP_DIR/$component"
  fi
  mv "$staging_dir" "$live_dir"
  echo "      $component 已更新"
}

echo "[3/4] 更新 Admin 和 H5"
mkdir -p "$FAWRS_HOME/admin" "$FAWRS_HOME"
deploy_web "admin-dist" "$PKG_DIR/admin-dist" "$FAWRS_HOME/admin/dist"
deploy_web "app-h5" "$PKG_DIR/app-h5" "$FAWRS_HOME/app-h5"

echo "[4/4] 重启 $SERVICE_NAME 并检查健康状态"
"$SYSTEMCTL_BIN" restart "$SERVICE_NAME"

for ((attempt = 1; attempt <= HEALTH_ATTEMPTS; attempt++)); do
  if "$CURL_BIN" -fsS --max-time 3 "$HEALTH_URL" >/dev/null 2>&1; then
    echo
    echo "部署成功，健康检查通过：$HEALTH_URL"
    echo "备份目录：$BACKUP_DIR"
    echo "未修改 $FAWRS_HOME/.env，也未自动执行任何 SQL。"
    if [[ -f "$PKG_DIR/mp-weixin.tar.gz" ]]; then
      echo "小程序包：$PKG_DIR/mp-weixin.tar.gz（需另行用微信开发者工具或第三方流程上传）。"
    fi
    exit 0
  fi
  sleep 2
done

echo
echo "后端在 $((HEALTH_ATTEMPTS * 2)) 秒内未通过健康检查。" >&2
echo "备份目录：$BACKUP_DIR" >&2
"$SYSTEMCTL_BIN" status "$SERVICE_NAME" --no-pager -l || true
if command -v journalctl >/dev/null 2>&1; then
  journalctl -u "$SERVICE_NAME" --since "10 min ago" --no-pager | tail -160 || true
fi
exit 1

#!/usr/bin/env bash
# OEM 品牌包一键构建：管理端 dist（注入品牌）+ 服务端品牌配置样例 + 门店端 manifest 片段
# 用法: deploy/brand-pack.sh <brand.env> [out_dir]   （out_dir 默认 deploy/out/brand-时间戳）
# 品牌键见 deploy/brand.example.env。构建后请执行 deploy/brand-check.sh 校验产物。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${1:?用法: brand-pack.sh <brand.env> [out_dir]}"
OUT_DIR="${2:-$ROOT/deploy/out/brand-$(date +%Y%m%d-%H%M%S)}"

# shellcheck disable=SC1090
source "$ENV_FILE"
: "${BRAND_NAME:?brand.env 缺少 BRAND_NAME}"
: "${BRAND_COPYRIGHT:?brand.env 缺少 BRAND_COPYRIGHT}"
: "${BRAND_APP_NAME:?brand.env 缺少 BRAND_APP_NAME}"
BRAND_PLATFORM_NAME="${BRAND_PLATFORM_NAME:-$BRAND_NAME}"
BRAND_SERVICE_PHONE="${BRAND_SERVICE_PHONE:-}"
BRAND_FAVICON="${BRAND_FAVICON:-}"

# Node 环境（要求 >= 20.19；本机 nvm v22 兜底）
node_major="$(node -v 2>/dev/null | sed 's/v\([0-9]*\).*/\1/' || echo 0)"
if [ "${node_major:-0}" -lt 20 ] && [ -d "$HOME/.nvm/versions/node/v22.22.2/bin" ]; then
  export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
fi
echo "[brand-pack] node $(node -v) / npm $(npm -v)"
echo "[brand-pack] 品牌: $BRAND_NAME"
mkdir -p "$OUT_DIR"

# 1) 管理端 dist（进程环境变量优先于 .env 文件——Vite 机制）
echo "[brand-pack] 构建管理端 dist ..."
(
  cd "$ROOT/admin"
  VITE_APP_TITLE="$BRAND_NAME" \
  VITE_APP_COPYRIGHT="$BRAND_COPYRIGHT" \
  VITE_APP_LOGO_TITLE="$BRAND_NAME" \
  npm run build:prod
)
cp -R "$ROOT/admin/dist" "$OUT_DIR/admin-dist"
# favicon 替换（不改动仓库，直接替换产物）
if [ -n "$BRAND_FAVICON" ]; then
  cp "$BRAND_FAVICON" "$OUT_DIR/admin-dist/favicon.ico"
  echo "[brand-pack] favicon 已替换: $BRAND_FAVICON"
fi

# 2) 服务端品牌配置样例（随 deploy/.env 一起加载；键名与 application.yml 占位一一对应）
cat > "$OUT_DIR/server-brand.env" <<ENVEOF
# 服务端品牌配置（追加到部署机 /opt/fawrs/.env，重启 fawrs-server 生效）
SPRING_APPLICATION_NAME=$BRAND_NAME
FAWRS_BRAND_PLATFORM_NAME=$BRAND_PLATFORM_NAME
FAWRS_BRAND_SERVICE_PHONE=$BRAND_SERVICE_PHONE
FAWRS_BRAND_LOGO=
ENVEOF

# 3) 门店端 manifest 片段（App/小程序出包前合并进 app/src/manifest.json 的 name/description）
cat > "$OUT_DIR/app-manifest.snippet.json" <<JSONEOF
{
  "name": "$BRAND_APP_NAME",
  "description": "$BRAND_NAME-门店端"
}
JSONEOF

# 4) 清单
cat > "$OUT_DIR/MANIFEST.txt" <<MANEOF
OEM 品牌包
构建时间: $(date '+%Y-%m-%d %H:%M:%S')
品牌清单: $ENV_FILE
产品全称: $BRAND_NAME
页脚版权: $BRAND_COPYRIGHT
门店端名: $BRAND_APP_NAME
平台品牌: $BRAND_PLATFORM_NAME
客服电话: ${BRAND_SERVICE_PHONE:-（空）}
内容:
  admin-dist/                管理端构建产物（部署到 Nginx html 目录）
  server-brand.env           服务端品牌配置样例（并入 /opt/fawrs/.env）
  app-manifest.snippet.json  门店端 manifest 片段（出包前合并）
MANEOF

echo "[brand-pack] 完成: $OUT_DIR"
echo "[brand-pack] 请执行校验: deploy/brand-check.sh $OUT_DIR/admin-dist $ENV_FILE"

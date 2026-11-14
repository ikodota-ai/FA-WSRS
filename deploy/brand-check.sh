#!/usr/bin/env bash
# 品牌产物断言：dist 中品牌键生效 且 无默认品牌残留（博翔/RuoYi/RuoYi-Vue-Plus/博翔软件）
# 用法: deploy/brand-check.sh <dist_dir> <brand.env>
set -euo pipefail

DIST="${1:?用法: brand-check.sh <dist_dir> <brand.env>}"
ENV_FILE="${2:?缺少 brand.env}"
# shellcheck disable=SC1090
source "$ENV_FILE"
: "${BRAND_NAME:?}"; : "${BRAND_COPYRIGHT:?}"

fail=0
ok()   { echo "  OK  $1"; }
bad()  { echo " FAIL $1"; fail=1; }

echo "[brand-check] $DIST"
if grep -qF "$BRAND_NAME" "$DIST/index.html"; then ok "index.html 标题含品牌名"; else bad "index.html 标题含品牌名"; fi
if grep -rqF "$BRAND_NAME" "$DIST"; then ok "产物含品牌名（$BRAND_NAME）"; else bad "产物含品牌名"; fi
if grep -rqF "$BRAND_COPYRIGHT" "$DIST"; then ok "产物含版权（$BRAND_COPYRIGHT）"; else bad "产物含版权"; fi
for word in 博翔 RuoYi-Vue-Plus RuoYi; do
  if [[ "$BRAND_NAME $BRAND_COPYRIGHT" != *"$word"* ]]; then
    if grep -rql "$word" "$DIST"; then bad "无残留字样: $word"; else ok "无残留字样: $word"; fi
  fi
done

if [ "$fail" = "0" ]; then echo "[brand-check] 全部通过"; else echo "[brand-check] 存在失败项" >&2; exit 1; fi

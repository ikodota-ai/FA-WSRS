#!/usr/bin/env bash
# OEM 许可签发工具（软件方保管私钥；仅依赖 openssl）
#   keygen <dir>                                   生成 RSA 密钥对（私钥保密，公钥 Base64 配到 fawrs.license.public-key）
#   sign <private.pem> <out.lic> [选项]             签发许可文件
#     选项: --issuer 名称 --expires YYYY-MM-DD --tenant-limit N(-1 不限) --machines fp1,fp2(空=浮动) --note 备注
# 机器指纹由代理商在目标机执行 deploy/machine-fingerprint.sh 提供。
set -euo pipefail

b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

cmd="${1:?用法: license-gen.sh keygen <dir> | sign <private.pem> <out.lic> [选项]}"

if [ "$cmd" = "keygen" ]; then
  dir="${2:?缺输出目录}"
  mkdir -p "$dir"
  openssl genrsa -out "$dir/license-private.pem" 2048 2>/dev/null
  openssl rsa -in "$dir/license-private.pem" -pubout -out "$dir/license-public.pem" 2>/dev/null
  pub="$(openssl rsa -in "$dir/license-private.pem" -pubout -outform DER 2>/dev/null | openssl base64 -A)"
  echo "[license-gen] 密钥对已生成: $dir/license-private.pem（保密！） / license-public.pem"
  echo "[license-gen] 配置到服务端 application.yml（或环境变量 FAWRS_LICENSE_PUBLIC_KEY）:"
  echo "  fawrs.license.public-key: $pub"
  exit 0
fi

if [ "$cmd" = "sign" ]; then
  key="${2:?缺私钥}"; out="${3:?缺输出文件}"; shift 3
  issuer=""; expires=""; limit="-1"; machines=""; note=""
  while [ $# -gt 0 ]; do
    case "$1" in
      --issuer) issuer="$2"; shift 2;;
      --expires) expires="$2"; shift 2;;
      --tenant-limit) limit="$2"; shift 2;;
      --machines) machines="$2"; shift 2;;
      --note) note="$2"; shift 2;;
      *) echo "未知参数 $1" >&2; exit 1;;
    esac
  done
  : "${issuer:?缺 --issuer}"; : "${expires:?缺 --expires YYYY-MM-DD}"
  # 固定键序 payload（验签按原文重算，键序不影响；生成端与 Java 端均按此模板）
  mc_json=""
  if [ -n "$machines" ]; then
    IFS=',' read -ra arr <<< "$machines"
    for m in "${arr[@]}"; do mc_json="${mc_json}\"${m}\","; done
    mc_json="${mc_json%,}"
  fi
  payload="$(printf '{"issuer":"%s","machineCodes":[%s],"expiresAt":"%s","tenantLimit":%s,"issuedAt":"%s","note":"%s"}' \
    "$issuer" "$mc_json" "$expires" "$limit" "$(date '+%Y-%m-%d')" "$note")"
  sig="$(printf '%s' "$payload" | openssl dgst -sha256 -sign "$key" | b64url)"
  jb64="$(printf '%s' "$payload" | b64url)"
  echo "${jb64}.${sig}" > "$out"
  echo "[license-gen] 已签发: $out"
  echo "[license-gen] payload: $payload"
  exit 0
fi

echo "未知命令 $cmd" >&2; exit 1

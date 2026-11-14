#!/usr/bin/env bash
# 输出本机机器指纹候选（每行一个 sha256(mac|hostname)），与服务端 MachineFingerprint 算法一致
# 用法: deploy/machine-fingerprint.sh   → 把输出的一行（或全部）交给软件方签发 license
set -euo pipefail

host="$(hostname | tr 'A-Z' 'a-z')"

# 收集 MAC（小写、去冒号、去全零、排序去重）
if [ -d /sys/class/net ]; then
  macs="$(cat /sys/class/net/*/address 2>/dev/null | grep -v '^00:00:00:00:00:00$' || true)"
else
  macs="$(ifconfig -a 2>/dev/null | awk '/ether /{print $2}' || true)"
fi
macs="$(echo "$macs" | tr 'A-Z' 'a-z' | tr -d ':' | sort -u | grep -v '^$' || true)"

if [ -z "$macs" ]; then
  echo "[machine-fingerprint] 未找到物理 MAC" >&2
  exit 1
fi

sha() {
  if command -v sha256sum >/dev/null 2>&1; then
    printf '%s' "$1" | sha256sum | cut -d' ' -f1
  else
    printf '%s' "$1" | shasum -a 256 | cut -d' ' -f1
  fi
}

echo "$macs" | while read -r mac; do
  sha "$mac|$host"
done

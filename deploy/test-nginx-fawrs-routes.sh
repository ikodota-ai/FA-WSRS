#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NGINX_BIN="${NGINX_BIN:-nginx}"
NGINX_PORT="${NGINX_PORT:-18081}"
BACKEND_PORT="${BACKEND_PORT:-18082}"
TMP_DIR="$(mktemp -d)"
BACKEND_PID=""

cleanup() {
  if [[ -f "$TMP_DIR/nginx.pid" ]]; then
    "$NGINX_BIN" -e "$TMP_DIR/error.log" -c "$TMP_DIR/nginx.conf" -p "$TMP_DIR" -s stop >/dev/null 2>&1 || true
  fi
  if [[ -n "$BACKEND_PID" ]]; then
    kill "$BACKEND_PID" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

mkdir -p "$TMP_DIR/backend/fawrs/product" "$TMP_DIR/backend/fawrs/qrcode" \
  "$TMP_DIR/backend/fawrs/wechatopen" "$TMP_DIR/backend/fawrs/pay" \
  "$TMP_DIR/backend/fawrs/risk/handle"
printf 'BACKEND-NOTIFY\n' > "$TMP_DIR/backend/fawrs/notify"
printf 'BACKEND-PRODUCT\n' > "$TMP_DIR/backend/fawrs/product/list"
printf 'BACKEND-QR\n' > "$TMP_DIR/backend/fawrs/qrcode/r"
printf 'BACKEND-WECHAT\n' > "$TMP_DIR/backend/fawrs/wechatopen/landing"
printf 'BACKEND-PAY\n' > "$TMP_DIR/backend/fawrs/pay/notify"
printf 'BACKEND-RISK\n' > "$TMP_DIR/backend/fawrs/risk/handle/token"

python3 -m http.server "$BACKEND_PORT" --bind 127.0.0.1 --directory "$TMP_DIR/backend" >"$TMP_DIR/backend.log" 2>&1 &
BACKEND_PID=$!

for _ in $(seq 1 30); do
  if curl -fsS "http://127.0.0.1:$BACKEND_PORT/fawrs/notify" >/dev/null 2>&1; then
    break
  fi
  sleep 0.2
done
curl -fsS "http://127.0.0.1:$BACKEND_PORT/fawrs/notify" >/dev/null

cat > "$TMP_DIR/nginx.conf" <<EOF
pid $TMP_DIR/nginx.pid;
error_log $TMP_DIR/error.log;
events {}
http {
  access_log off;
  client_body_temp_path $TMP_DIR/client-body;
  proxy_temp_path $TMP_DIR/proxy;
  fastcgi_temp_path $TMP_DIR/fastcgi;
  uwsgi_temp_path $TMP_DIR/uwsgi;
  scgi_temp_path $TMP_DIR/scgi;
  upstream fawrs_backend {
    server 127.0.0.1:$BACKEND_PORT;
  }
  server {
    listen 127.0.0.1:$NGINX_PORT;
    location = /index.html {
      return 200 'SPA-INDEX\n';
    }
    include $ROOT_DIR/deploy/nginx-fawrs-routes.conf;
  }
}
EOF

"$NGINX_BIN" -e "$TMP_DIR/error.log" -t -c "$TMP_DIR/nginx.conf" -p "$TMP_DIR"
"$NGINX_BIN" -e "$TMP_DIR/error.log" -c "$TMP_DIR/nginx.conf" -p "$TMP_DIR"

for _ in $(seq 1 30); do
  if curl -fsS "http://127.0.0.1:$NGINX_PORT/index.html" >/dev/null 2>&1; then
    break
  fi
  sleep 0.2
done

assert_response() {
  local path="$1"
  local accept="$2"
  local expected="$3"
  local actual
  actual="$(curl -fsS -H "Accept: $accept" "http://127.0.0.1:$NGINX_PORT$path")"
  if [[ "$actual" != *"$expected"* ]]; then
    echo "FAIL: $path Accept=$accept，期望包含 $expected，实际：$actual" >&2
    cat "$TMP_DIR/error.log" >&2 || true
    exit 1
  fi
}

assert_response '/fawrs/notify' 'text/html,application/xhtml+xml' 'SPA-INDEX'
assert_response '/fawrs/notify' 'application/json' 'BACKEND-NOTIFY'
assert_response '/fawrs/product/list' 'application/json' 'BACKEND-PRODUCT'
assert_response '/fawrs/qrcode/r' 'text/html' 'BACKEND-QR'
assert_response '/fawrs/wechatopen/landing' 'text/html' 'BACKEND-WECHAT'
assert_response '/fawrs/pay/notify' '*/*' 'BACKEND-PAY'
assert_response '/fawrs/risk/handle/token' 'text/html,application/xhtml+xml' 'BACKEND-RISK'

echo 'PASS: Admin 页面刷新回 SPA，接口、领奖和手机风控页继续直转后端'

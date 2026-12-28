#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPDATE_SCRIPT="${UPDATE_SCRIPT:-$ROOT_DIR/deploy/server-update.sh}"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

FAWRS_HOME="$TMP_DIR/home"
PKG_DIR="$TMP_DIR/package"
BIN_DIR="$TMP_DIR/bin"
mkdir -p "$FAWRS_HOME/admin/dist/assets" "$PKG_DIR/admin-dist/assets" "$BIN_DIR"

printf 'new backend\n' > "$PKG_DIR/ruoyi-admin.jar"
printf '<html>new</html>\n' > "$PKG_DIR/admin-dist/index.html"
printf 'new chunk\n' > "$PKG_DIR/admin-dist/assets/new-chunk.js"
printf '<html>old</html>\n' > "$FAWRS_HOME/admin/dist/index.html"
printf 'old chunk\n' > "$FAWRS_HOME/admin/dist/assets/old-chunk.js"

cat > "$BIN_DIR/systemctl" <<'EOF'
#!/usr/bin/env bash
exit 0
EOF
cat > "$BIN_DIR/curl" <<'EOF'
#!/usr/bin/env bash
exit 0
EOF
chmod +x "$BIN_DIR/systemctl" "$BIN_DIR/curl"

FAWRS_HOME="$FAWRS_HOME" \
FAWRS_SYSTEMCTL="$BIN_DIR/systemctl" \
FAWRS_CURL="$BIN_DIR/curl" \
FAWRS_HEALTH_ATTEMPTS=1 \
bash "$UPDATE_SCRIPT" "$PKG_DIR" > "$TMP_DIR/update.log"

test -f "$FAWRS_HOME/admin/dist/assets/new-chunk.js"
test -f "$FAWRS_HOME/admin/dist/assets/old-chunk.js"
grep -q 'new' "$FAWRS_HOME/admin/dist/index.html"

echo "PASS: 发版后新旧哈希资源同时保留"

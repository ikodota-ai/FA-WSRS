#!/bin/bash
# FA-WSRS 轻量日志告警：增量扫描应用日志 ERROR，命中即推 webhook（钉钉/企微机器人占位）
# crontab: */5 * * * * /opt/fawrs/deploy/log-alert.sh
set -uo pipefail

LOG_FILE=${LOG_FILE:-/opt/fawrs/server/logs/sys-error.log}
STATE_FILE=${STATE_FILE:-/tmp/fawrs-alert.offset}
WEBHOOK=${WEBHOOK:-}   # 例：https://oapi.dingtalk.com/robot/send?access_token=xxx

[ -f "$LOG_FILE" ] || exit 0
LAST=$(cat "$STATE_FILE" 2>/dev/null || echo 0)
SIZE=$(stat -c%s "$LOG_FILE" 2>/dev/null || stat -f%z "$LOG_FILE")
[ "$SIZE" -lt "$LAST" ] && LAST=0    # 日志轮转后从头读

NEW_ERRORS=$(tail -c +$((LAST + 1)) "$LOG_FILE" | grep -c "ERROR" || true)
echo "$SIZE" > "$STATE_FILE"

if [ "$NEW_ERRORS" -gt 0 ] && [ -n "$WEBHOOK" ]; then
  curl -s -X POST "$WEBHOOK" -H 'Content-Type: application/json' \
    -d "{\"msgtype\":\"text\",\"text\":{\"content\":\"[FA-WSRS] 最近5分钟新增 ${NEW_ERRORS} 条 ERROR 日志，请关注 $(hostname)\"}}" > /dev/null
fi

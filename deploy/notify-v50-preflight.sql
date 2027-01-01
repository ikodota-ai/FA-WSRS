-- V50 通知归属与场景订阅：执行前只读检查（MySQL 5.7，不修改数据）
-- 前置：V43 已执行，notify_receiver / notify_log 存在。
-- 若 V50 字段或表已存在，停止重复执行迁移，直接运行 notify-v50-postcheck.sql。

SELECT DATABASE() AS current_database, VERSION() AS mysql_version, NOW() AS checked_at;

SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND ((table_name = 'notify_receiver' AND column_name IN ('owner_scope', 'owner_id'))
    OR (table_name = 'notify_log' AND column_name = 'dedupe_key'))
ORDER BY table_name, column_name;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('notify_subscription', 'notify_scene_policy')
ORDER BY table_name;

SELECT principal_type, COUNT(*) AS receiver_count
FROM notify_receiver
GROUP BY principal_type
ORDER BY principal_type;

SELECT tenant_id, COUNT(*) AS receiver_count
FROM notify_receiver
GROUP BY tenant_id
HAVING COUNT(*) > 1000
ORDER BY receiver_count DESC;

SELECT COUNT(*) AS null_tenant_receiver_count
FROM notify_receiver
WHERE tenant_id IS NULL OR tenant_id = '';

SELECT COUNT(*) AS notify_receiver_table_exists
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name = 'notify_receiver';

-- V50 通知归属与场景订阅：执行后只读检查。

SELECT owner_scope, COUNT(*) AS receiver_count
FROM notify_receiver
GROUP BY owner_scope
ORDER BY owner_scope;

SELECT COUNT(*) AS invalid_owner_count
FROM notify_receiver
WHERE owner_scope NOT IN ('PLATFORM', 'TENANT', 'MERCHANT', 'STORE', 'SELF')
   OR (owner_scope IN ('MERCHANT', 'STORE', 'SELF') AND owner_id IS NULL);

SELECT COUNT(*) AS subscription_count,
       COUNT(DISTINCT receiver_id) AS receiver_count
FROM notify_subscription;

SELECT COUNT(*) AS orphan_subscription_count
FROM notify_subscription s
LEFT JOIN notify_receiver r ON r.id = s.receiver_id
WHERE r.id IS NULL OR r.tenant_id <> s.tenant_id;

SELECT scene, enabled, COUNT(*) AS subscription_count
FROM notify_subscription
GROUP BY scene, enabled
ORDER BY scene, enabled;

SELECT COUNT(*) AS null_dedupe_allowed_count
FROM notify_log
WHERE dedupe_key IS NULL;

SELECT table_name, column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND ((table_name = 'notify_receiver' AND column_name IN ('owner_scope', 'owner_id'))
    OR (table_name = 'notify_log' AND column_name = 'dedupe_key'))
ORDER BY table_name, ordinal_position;

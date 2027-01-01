-- V50 通知归属、场景级订阅、企业策略和自动投递幂等键。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/notify-v50-preflight.sql。

ALTER TABLE notify_receiver
  ADD COLUMN owner_scope varchar(20) NULL COMMENT 'PLATFORM/TENANT/MERCHANT/STORE/SELF' AFTER tenant_id,
  ADD COLUMN owner_id bigint NULL COMMENT 'MERCHANT/STORE/SELF对应主体ID；TENANT为空' AFTER owner_scope,
  ADD KEY idx_notify_receiver_owner (tenant_id, owner_scope, owner_id);

UPDATE notify_receiver
SET owner_scope = CASE principal_type
      WHEN 'MERCHANT' THEN 'MERCHANT'
      WHEN 'STORE' THEN 'STORE'
      WHEN 'SALESPERSON' THEN 'SELF'
      ELSE 'TENANT'
    END,
    owner_id = CASE principal_type
      WHEN 'MERCHANT' THEN principal_id
      WHEN 'STORE' THEN principal_id
      WHEN 'SALESPERSON' THEN principal_id
      ELSE NULL
    END;

ALTER TABLE notify_receiver
  MODIFY COLUMN owner_scope varchar(20) NOT NULL DEFAULT 'TENANT';

CREATE TABLE notify_subscription (
  id bigint AUTO_INCREMENT PRIMARY KEY,
  tenant_id varchar(20) NOT NULL COMMENT '冗余租户ID，便于审计和清理',
  receiver_id bigint NOT NULL,
  scene varchar(40) NOT NULL,
  enabled tinyint(1) NOT NULL DEFAULT 1,
  channels varchar(500) NOT NULL DEFAULT 'IN_APP',
  create_time datetime NULL,
  update_time datetime NULL,
  UNIQUE KEY uk_notify_subscription_scene (receiver_id, scene),
  KEY idx_notify_subscription_tenant_scene (tenant_id, scene, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接收人场景级通知订阅';

CREATE TABLE notify_scene_policy (
  id bigint AUTO_INCREMENT PRIMARY KEY,
  tenant_id varchar(20) NOT NULL,
  scene varchar(40) NOT NULL,
  enabled tinyint(1) NOT NULL DEFAULT 1,
  allowed_channels varchar(500) NOT NULL,
  digest_time varchar(5) NULL COMMENT 'HH:mm；汇总时区Asia/Shanghai',
  sms_monthly_limit int NULL COMMENT 'NULL使用平台默认；0停用场景短信',
  create_time datetime NULL,
  update_time datetime NULL,
  UNIQUE KEY uk_notify_policy_scene (tenant_id, scene),
  KEY idx_notify_policy_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业通知场景治理策略';

ALTER TABLE notify_log
  ADD COLUMN dedupe_key varchar(191) NULL COMMENT '自动投递幂等键；人工重发为空或沿用原日志' AFTER batch_no,
  ADD UNIQUE KEY uk_notify_dedupe (tenant_id, dedupe_key);

INSERT IGNORE INTO notify_subscription
  (tenant_id, receiver_id, scene, enabled, channels, create_time, update_time)
SELECT r.tenant_id, r.id,
       TRIM(SUBSTRING_INDEX(SUBSTRING_INDEX(r.scenes, ',', n.n), ',', -1)),
       1,
       NULLIF(r.channels, ''),
       COALESCE(r.create_time, NOW()), NOW()
FROM notify_receiver r
JOIN (
  SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5
  UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9 UNION ALL SELECT 10
  UNION ALL SELECT 11 UNION ALL SELECT 12 UNION ALL SELECT 13 UNION ALL SELECT 14 UNION ALL SELECT 15
  UNION ALL SELECT 16 UNION ALL SELECT 17 UNION ALL SELECT 18 UNION ALL SELECT 19 UNION ALL SELECT 20
  UNION ALL SELECT 21 UNION ALL SELECT 22 UNION ALL SELECT 23 UNION ALL SELECT 24 UNION ALL SELECT 25
  UNION ALL SELECT 26 UNION ALL SELECT 27 UNION ALL SELECT 28 UNION ALL SELECT 29 UNION ALL SELECT 30
  UNION ALL SELECT 31 UNION ALL SELECT 32 UNION ALL SELECT 33 UNION ALL SELECT 34 UNION ALL SELECT 35
  UNION ALL SELECT 36 UNION ALL SELECT 37 UNION ALL SELECT 38 UNION ALL SELECT 39 UNION ALL SELECT 40
  UNION ALL SELECT 41 UNION ALL SELECT 42 UNION ALL SELECT 43 UNION ALL SELECT 44 UNION ALL SELECT 45
  UNION ALL SELECT 46 UNION ALL SELECT 47 UNION ALL SELECT 48 UNION ALL SELECT 49 UNION ALL SELECT 50
) n ON n.n <= 1 + CHAR_LENGTH(r.scenes) - CHAR_LENGTH(REPLACE(r.scenes, ',', ''))
WHERE r.scenes IS NOT NULL AND TRIM(r.scenes) <> ''
  AND TRIM(SUBSTRING_INDEX(SUBSTRING_INDEX(r.scenes, ',', n.n), ',', -1)) <> '';

UPDATE notify_subscription SET channels = 'IN_APP' WHERE channels IS NULL OR channels = '';

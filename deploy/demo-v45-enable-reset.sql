-- 首次手动重置并验收后，再开启 990424 每日 04:00 自动重置。
UPDATE sys_config
SET config_value = 'reset', update_time = NOW()
WHERE tenant_id = '000000' AND config_key = 'fawrs.demo.mode'
  AND EXISTS (SELECT 1 FROM sys_tenant WHERE tenant_id = '990424');

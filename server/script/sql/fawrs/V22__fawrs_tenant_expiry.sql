-- V22 M14.1 租户到期管理：提醒天数 + 到期自动停用开关
-- 登录到期拦截由框架 SysLoginService.checkTenant 自带（tenant.expired），此处补提醒与状态巡检
INSERT INTO sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, remark) VALUES
(900005, '租户到期提醒天数', 'fawrs.tenant.expiry-remind-days', '7', 'N', 1, NOW(), '企业到期前 N 天登录横幅提醒（0=关闭提醒）'),
(900006, '租户到期自动停用', 'fawrs.tenant.expiry-auto-disable', '1', 'N', 1, NOW(), '1=定时巡检到期企业自动停用；0=仅框架登录拦截');

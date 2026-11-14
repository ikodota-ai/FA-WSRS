-- V20 M13 演示模式（后台可配置三态：off/readonly/reset）
-- fawrs.demo.mode=off 关闭（默认）| readonly 演示租户只读 | reset 可写+每日自动重置
-- fawrs.demo.tenants 演示租户号逗号列表；fawrs.demo.reset-time 每日重置时刻（HH:mm）
INSERT INTO sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, remark) VALUES
(900001, '演示模式', 'fawrs.demo.mode', 'off', 'N', 1, NOW(), 'off关闭/readonly只读/reset可写+每日重置'),
(900002, '演示租户列表', 'fawrs.demo.tenants', '100001,100002', 'N', 1, NOW(), '逗号分隔的演示租户号'),
(900003, '演示重置时刻', 'fawrs.demo.reset-time', '04:00', 'N', 1, NOW(), 'reset 模式下每日自动重置时刻（HH:mm）');

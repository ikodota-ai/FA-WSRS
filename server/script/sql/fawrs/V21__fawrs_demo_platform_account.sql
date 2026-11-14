-- V21 M13.1 平台演示只读账号 demo/123456（专门角色 pdemo；范围企业A/B；写操作 M13 拦截器 403）
-- admin 保持超管不进演示；demo 仅见 100001/100002 及平台业务全景（只读）
INSERT INTO sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark) VALUES
(900021, '000000', '平台演示只读', 'pdemo', 3, '2', 1, 1, '0', '0', 1, NOW(), 'M13 平台演示专用：只读+范围企业A/B（写操作由演示拦截器拒绝）');

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
(900021, 9100),(900021, 9101),(900021, 9102),(900021, 9103),(900021, 9104),
(900021, 9105),(900021, 9106),(900021, 9108),(900021, 9109),(900021, 9110),
(900021, 121),(900021, 122);

INSERT INTO sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, create_by, create_time, remark) VALUES
(900021, '000000', 103, 'demo', '平台演示（只读）', 'sys_user', '', '', '0', NULL,
'$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', 1, NOW(), 'M13 平台演示只读账号（demo/123456），数据范围企业A/B');

INSERT INTO sys_user_role (user_id, role_id) VALUES (900021, 900021);

INSERT INTO platform_user_ext (user_id, tenant_id, tenant_quota, create_by, create_time) VALUES
(900021, '000000', 0, 1, NOW());

INSERT INTO user_tenant_scope (tenant_id, user_id, scoped_tenant_id, create_by, create_time) VALUES
('000000', 900021, '100001', 1, NOW()),
('000000', 900021, '100002', 1, NOW());

-- 只读账号清单（逗号分隔用户名；清单内账号写操作一律 403，独立于 fawrs.demo.mode 始终生效）
INSERT INTO sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, remark) VALUES
(900004, '演示只读账号', 'fawrs.demo.readonly-users', 'demo', 'N', 1, NOW(), '逗号分隔用户名；清单内账号写操作一律403（独立于演示模式开关始终生效）');

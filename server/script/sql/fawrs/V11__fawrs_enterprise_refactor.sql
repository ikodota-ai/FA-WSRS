-- V11 组织模型重构（租户中性化→企业；PRD §18.1 B 方案 / M11-11.0）
-- ① 术语迁移：界面显示名统一「企业」（添加租户=添加企业）；② M4 独立厂家域删除；
-- ③ factory_id / payer_factory_id 关联列下线。新装按 V1→V11 顺序执行即可，存量库执行本文件完成迁移。

-- 1) RuoYi 租户管理 → 企业管理
update sys_menu set menu_name = '企业管理', remark = '企业管理目录' where menu_id = 6;
update sys_menu set menu_name = '企业管理', remark = '企业管理菜单' where menu_id = 121;
update sys_menu set menu_name = '企业套餐管理' where menu_id = 122;
update sys_menu set menu_name = '企业查询' where menu_id = 1606;
update sys_menu set menu_name = '企业新增' where menu_id = 1607;
update sys_menu set menu_name = '企业修改' where menu_id = 1608;
update sys_menu set menu_name = '企业删除' where menu_id = 1609;
update sys_menu set menu_name = '企业导出' where menu_id = 1610;
update sys_menu set menu_name = '企业套餐查询' where menu_id = 1611;
update sys_menu set menu_name = '企业套餐新增' where menu_id = 1612;
update sys_menu set menu_name = '企业套餐修改' where menu_id = 1613;
update sys_menu set menu_name = '企业套餐删除' where menu_id = 1614;
update sys_menu set menu_name = '企业套餐导出' where menu_id = 1615;

-- 2) 业务域目录 批发业务 → 企业业务
update sys_menu set menu_name = '企业业务', remark = 'FA-WSRS 企业业务域' where menu_id = 9000;

-- 3) 套餐与角色命名
update sys_tenant_package set package_name = '企业标准套餐', remark = 'FA-WSRS 企业租户默认套餐' where package_id = 900001;
update sys_role set role_name = '企业管理员' where role_id in (900001, 900002);

-- 4) 删除 M4 独立厂家域（菜单/角色菜单关联/厂家套餐；看板大屏并入企业视图复用 M2）
delete from sys_role_menu where menu_id in (9107, 9200, 9201, 9202, 9203, 9204);
delete from sys_menu where menu_id in (9107, 9200, 9201, 9202, 9203, 9204);
delete from sys_tenant_package where package_id = 900003;

-- 5) 厂家关联列下线（代充值链路随厂家域一并移除）
alter table tenant_billing_config drop column factory_id;
alter table pay_order drop column payer_factory_id;

-- 6) 厂家域表删除（factory/factory_tenant；M4 厂家域随 11.0 整体下线）
drop table if exists factory_tenant;
drop table if exists factory;

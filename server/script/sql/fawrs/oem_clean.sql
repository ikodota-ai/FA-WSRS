-- OEM 种子裁剪（deploy/gen-oem-seed.sh 在合并 ry_vue_5.X.sql + fawrs/V*.sql 后执行）
-- 目的：去除若依演示数据与外链/演示菜单，平台信息改中性占位；不删任何业务/框架种子
-- 注意：本文件随迁移演进维护——新增演示性种子时应在此追加对应清理

-- 平台租户与根部门改中性占位（代理商上线后在「租户管理/部门管理」改为自有公司名）
update sys_tenant set company_name='平台公司', contact_user_name='管理员', contact_phone='', intro='平台管理租户' where tenant_id='000000';
update sys_dept set dept_name='平台公司', leader=null, phone=null, email='' where dept_id=100;

-- 管理员账号去个人化并挂回根部门
update sys_user set nick_name='系统管理员', email='', dept_id=100 where user_id=1;

-- 删除演示部门树（保留根部门 100）
delete from sys_dept where dept_id between 101 and 109;

-- 删除演示用户/角色/岗位及其关联
delete from sys_user where user_id in (3,4);
delete from sys_user_role where user_id in (3,4) or role_id in (3,4);
delete from sys_role_menu where role_id in (3,4);
delete from sys_role_dept where role_id in (3,4);
delete from sys_role where role_id in (3,4);
delete from sys_post;

-- 删除外链/演示菜单（PLUS官网=4、测试菜单=5 及其子菜单 1500/1501）
delete from sys_menu where menu_id in (4,5) or parent_id in (4,5);
delete from sys_role_menu where menu_id in (4,5,1500,1501);

-- V2 内嵌演示批发商（100001/100002）账号体系裁剪（批发商套餐 900001 与其菜单定义保留）
delete from sys_user where user_id in (900001,900002);
delete from sys_user_role where user_id in (900001,900002) or role_id in (900001,900002);
delete from sys_role_menu where role_id in (900001,900002);
delete from sys_role_dept where role_id in (900001,900002) or dept_id in (900001,900002);
delete from sys_role where role_id in (900001,900002);
delete from sys_dept where dept_id in (900001,900002);

-- V21 平台演示只读账号裁剪（生产/OEM 不带演示凭证 demo/123456）
delete from user_tenant_scope where user_id=900021;
delete from platform_user_ext where user_id=900021;
delete from sys_user_role where user_id=900021 or role_id=900021;
delete from sys_role_menu where role_id=900021;
delete from sys_role where role_id=900021;
delete from sys_user where user_id=900021;

-- V3 内嵌演示租户字典/参数副本裁剪（000000 默认租户行保留）
delete from sys_dict_type where tenant_id in ('100001','100002');
delete from sys_dict_data where tenant_id in ('100001','100002');
delete from sys_config where tenant_id in ('100001','100002');

-- 演示菜单对应的演示表一并删除
drop table if exists test_demo;
drop table if exists test_tree;

-- 若依示例通知清除（框架演示数据）
delete from sys_notice;

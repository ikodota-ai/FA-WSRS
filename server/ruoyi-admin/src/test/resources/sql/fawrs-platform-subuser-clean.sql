-- FA-WSRS 平台子账号与代理商集成测试清理
-- 只清本测试创建的行（全表清会误伤 V21 平台演示账号范围行/其他测试类的种子，已留事故）
delete uts from user_tenant_scope uts join sys_user u on uts.user_id = u.user_id where u.user_name like 'itpag%';
delete uts from user_tenant_scope uts join sys_tenant t on uts.scoped_tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete pue from platform_user_ext pue join sys_user u on pue.user_id = u.user_id where u.user_name like 'itpag%';
delete ur from sys_user_role ur join sys_user u on ur.user_id = u.user_id where u.user_name like 'itpag%';
delete from sys_user where user_name like 'itpag%';
delete from sys_role_menu where role_id = 900201;
delete from sys_role where role_id = 900201;
-- 测试中开出的企业（itp企业%）及其框架同步数据
delete rd from sys_role_dept rd join sys_role r on rd.role_id = r.role_id join sys_tenant t on r.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete rm from sys_role_menu rm join sys_role r on rm.role_id = r.role_id join sys_tenant t on r.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete ur from sys_user_role ur join sys_user u on ur.user_id = u.user_id join sys_tenant t on u.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete u from sys_user u join sys_tenant t on u.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete r from sys_role r join sys_tenant t on r.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete d from sys_dept d join sys_tenant t on d.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete dt from sys_dict_type dt join sys_tenant t on dt.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete dd from sys_dict_data dd join sys_tenant t on dd.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete c from sys_config c join sys_tenant t on c.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete bf from billing_flow bf join sys_tenant t on bf.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete ta from tenant_account ta join sys_tenant t on ta.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete bc from tenant_billing_config bc join sys_tenant t on bc.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete po from pay_order po join sys_tenant t on po.tenant_id = t.tenant_id where t.company_name like 'itp企业%';
delete from sys_tenant where company_name like 'itp企业%';
delete from sys_tenant where tenant_id in ('100001', '100002');

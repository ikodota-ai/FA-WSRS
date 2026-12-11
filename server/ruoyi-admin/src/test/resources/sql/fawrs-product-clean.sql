-- FA-WSRS 商品导入集成测试清理
delete from sku_barcode where tenant_id in ('100001', '100002');
delete from product_sku where tenant_id in ('100001', '100002');
delete from product where tenant_id in ('100001', '100002');
delete from sys_user_role where user_id = 900401;
delete from sys_user where user_id = 900401;
delete from sys_role_menu where role_id = 900401;
delete from sys_role where role_id = 900401;
delete from sys_tenant where tenant_id in ('100001', '100002');

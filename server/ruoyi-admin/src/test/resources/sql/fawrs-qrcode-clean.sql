-- FA-WSRS 活码域集成测试清理
delete from qrcode_claim_log;
delete from qrcode_scan_log;
delete from qrcode_unique_code;
delete from qrcode_batch;
delete from qrcode_activity;
delete from qrcode_secret;
delete from sys_user_role where user_id = 900301;
delete from sys_user where user_id = 900301;
delete from sys_role_menu where role_id = 900301;
delete from sys_role where role_id = 900301;
delete from sys_tenant where tenant_id in ('100001', '100002');

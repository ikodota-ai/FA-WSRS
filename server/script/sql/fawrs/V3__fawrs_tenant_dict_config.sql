-- ----------------------------
-- FA-WSRS V3：为演示租户复制默认租户的字典与参数配置（对齐框架开户行为）
-- 主键非自增（框架雪花 id），SQL 内用变量递增生成
-- ----------------------------

set @dt := (select ifnull(max(dict_id), 0) from sys_dict_type);
insert into sys_dict_type (dict_id, tenant_id, dict_name, dict_type, create_by, create_time, remark)
select @dt := @dt + 1, t.tenant_id, s.dict_name, s.dict_type, 1, now(), s.remark
from sys_dict_type s join (select '100001' as tenant_id union select '100002') t
where s.tenant_id = '000000';

set @dd := (select ifnull(max(dict_code), 0) from sys_dict_data);
insert into sys_dict_data (dict_code, tenant_id, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, create_by, create_time, remark)
select @dd := @dd + 1, t.tenant_id, s.dict_sort, s.dict_label, s.dict_value, s.dict_type, s.css_class, s.list_class, s.is_default, 1, now(), s.remark
from sys_dict_data s join (select '100001' as tenant_id union select '100002') t
where s.tenant_id = '000000';

set @cf := (select ifnull(max(config_id), 0) from sys_config);
insert into sys_config (config_id, tenant_id, config_name, config_key, config_value, config_type, create_by, create_time, remark)
select @cf := @cf + 1, t.tenant_id, s.config_name, s.config_key, s.config_value, s.config_type, 1, now(), s.remark
from sys_config s join (select '100001' as tenant_id union select '100002') t
where s.tenant_id = '000000';

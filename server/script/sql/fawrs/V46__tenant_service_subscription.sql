-- V46 企业服务订阅、统一开户与续费。MySQL 5.7；可重复执行列迁移。

set @v46_ddl = (select if(count(*) = 0,
    'alter table tenant_billing_config add column billing_mode varchar(16) not null default ''ITEM'' comment ''ITEM按件/PERIOD包年包月/NONE不计费'' after alert_threshold',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'tenant_billing_config' and column_name = 'billing_mode');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

set @v46_ddl = (select if(count(*) = 0,
    'alter table tenant_billing_config add column trial_used char(1) not null default ''1'' comment ''是否已使用自动试用'' after billing_mode',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'tenant_billing_config' and column_name = 'trial_used');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;
alter table tenant_billing_config modify column trial_used char(1) not null default '0' comment '是否已使用自动试用';

set @v46_ddl = (select if(count(*) = 0,
    'alter table tenant_billing_config add column trial_start_time datetime null comment ''试用开始时间'' after trial_used',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'tenant_billing_config' and column_name = 'trial_start_time');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

set @v46_ddl = (select if(count(*) = 0,
    'alter table tenant_billing_config add column trial_end_time datetime null comment ''试用结束时间'' after trial_start_time',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'tenant_billing_config' and column_name = 'trial_end_time');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

set @v46_ddl = (select if(count(*) = 0,
    'alter table tenant_billing_config add column disabled_reason varchar(16) null comment ''EXPIRED到期停用/MANUAL人工停用'' after trial_end_time',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'tenant_billing_config' and column_name = 'disabled_reason');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

set @v46_ddl = (select if(count(*) = 0,
    'alter table pay_order add column order_type varchar(20) not null default ''ITEM_RECHARGE'' comment ''ITEM_RECHARGE/SERVICE_RENEW'' after order_no',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'pay_order' and column_name = 'order_type');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

alter table pay_order modify column package_id bigint null comment '按件档位id（快照；服务续费为空）';

set @v46_ddl = (select if(count(*) = 0,
    'alter table pay_order add column service_plan_id bigint null comment ''服务价格ID'' after package_id',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'pay_order' and column_name = 'service_plan_id');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

set @v46_ddl = (select if(count(*) = 0,
    'alter table pay_order add column service_months int null comment ''服务时长（月）'' after service_plan_id',
    'select 1') from information_schema.columns
    where table_schema = database() and table_name = 'pay_order' and column_name = 'service_months');
prepare v46_stmt from @v46_ddl; execute v46_stmt; deallocate prepare v46_stmt;

create table if not exists tenant_service_plan (
    id          bigint auto_increment primary key,
    name        varchar(64) not null comment '套餐名称，如包月/包年',
    months      int not null comment '服务月数',
    price       decimal(10,2) not null comment '售价（元）',
    sort        int not null default 0,
    status      char(1) not null default '0' comment '0上架 1下架',
    create_time datetime null,
    update_time datetime null,
    key idx_tsp_status_sort (status, sort)
) engine=innodb default charset=utf8mb4 comment='企业服务续费价格';

create table if not exists tenant_renewal_record (
    id                    bigint auto_increment primary key,
    tenant_id             varchar(20) not null,
    change_type           varchar(20) not null comment 'TRIAL/OFFLINE/WECHAT/ADMIN_ADJUST',
    plan_id               bigint null,
    order_no              varchar(64) null,
    months                int not null default 0,
    previous_expire_time  datetime null,
    new_expire_time       datetime null,
    amount_fen            int not null default 0,
    pay_channel           varchar(20) null comment 'WECHAT/OFFLINE_BANK/OFFLINE_WECHAT等',
    operator_id           bigint null,
    operator_name         varchar(64) null,
    remark                varchar(500) null,
    create_time           datetime not null,
    unique key uk_trr_order_no (order_no),
    key idx_trr_tenant_time (tenant_id, create_time)
) engine=innodb default charset=utf8mb4 comment='企业服务开通与续费记录';

insert into tenant_billing_config (tenant_id, billing_mode, trial_used, create_time, update_time)
select t.tenant_id, case when t.tenant_id = '000000' then 'NONE' else 'ITEM' end, '1', now(), now()
from sys_tenant t
where not exists (select 1 from tenant_billing_config c where c.tenant_id = t.tenant_id);

update tenant_billing_config set billing_mode = 'NONE' where tenant_id = '000000';
update tenant_billing_config set disabled_reason = 'MANUAL'
where disabled_reason is null
  and tenant_id in (select tenant_id from sys_tenant where status = '1');

insert into sys_config
    (config_id, tenant_id, config_name, config_key, config_value, config_type, create_by, create_time, remark)
select 900007, '000000', '新企业默认试用天数', 'fawrs.subscription.default-trial-days', '15', 'N', 1, now(), '新增企业默认可修改的试用天数，0=不赠送'
from dual where not exists (select 1 from sys_config where tenant_id = '000000' and config_key = 'fawrs.subscription.default-trial-days');

insert into sys_config
    (config_id, tenant_id, config_name, config_key, config_value, config_type, create_by, create_time, remark)
select 900008, '000000', '企业续费宽限期天数', 'fawrs.subscription.renew-grace-days', '7', 'N', 1, now(), '到期后允许后台管理员登录续费的天数'
from dual where not exists (select 1 from sys_config where tenant_id = '000000' and config_key = 'fawrs.subscription.renew-grace-days');

update sys_menu set menu_name = '用量与充值' where menu_id = 9101;
update sys_menu set menu_name = '按件充值档位' where menu_id = 9102;
update sys_menu set menu_name = '功能权限套餐' where menu_id = 122;

insert into sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
select 9113, '服务价格', 9100, 7, 'service-plan', 'fawrs/platform/servicePlan', 1, 0, 'C', '0', '0',
       'fawrs:platform:servicePlan', 'money', 1, now(), '包年包月开通与续费价格'
from dual where not exists (select 1 from sys_menu where menu_id = 9113);

insert into sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
select 9114, '企业续费', 9101, 13, '', null, 1, 0, 'F', '0', '0',
       'fawrs:platform:tenantRenew', '#', 1, now(), '线下开通、续期和查看续费记录'
from dual where not exists (select 1 from sys_menu where menu_id = 9114);

insert ignore into sys_role_menu (role_id, menu_id)
select role_id, 9113 from sys_role_menu where menu_id = 9101;
insert ignore into sys_role_menu (role_id, menu_id)
select role_id, 9114 from sys_role_menu where menu_id = 9101;

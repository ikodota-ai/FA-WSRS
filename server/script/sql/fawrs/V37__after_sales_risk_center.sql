-- V37 售后风控中心：规则、负责人、事件、预警、审计和通知投递。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/qrcode-v37-preflight.sql。

create table qrcode_risk_config (
    id                      bigint auto_increment primary key,
    tenant_id               varchar(20) not null comment '租户id',
    code_enabled            char(1) not null default '1' comment '码维度启用',
    code_threshold          int not null default 2 comment '触发次数',
    code_window_days        int not null default 0 comment '0=自上次解除后累计',
    code_actions            varchar(200) not null default 'NOTIFY,FREEZE_CODE_CLAIM',
    staff_enabled           char(1) not null default '1',
    staff_threshold         int not null default 2,
    staff_window_days       int not null default 30,
    staff_actions           varchar(200) not null default 'NOTIFY,FREEZE_STAFF_COMMISSION',
    store_enabled           char(1) not null default '0',
    store_threshold         int not null default 5,
    store_window_days       int not null default 30,
    store_actions           varchar(200) not null default 'NOTIFY',
    notify_channels         varchar(200) not null default 'IN_APP,WECOM' comment 'IN_APP必选，WECOM/WECHAT_MP/SMS可选',
    sms_escalation_minutes  int not null default 30 comment '0=关闭短信升级',
    handle_token_hours      int not null default 24,
    create_time             datetime null,
    update_time             datetime null,
    unique key uk_qrc_tenant (tenant_id)
) engine=innodb default charset=utf8mb4 comment='售后风险规则';

create table qrcode_risk_recipient (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20) not null,
    name          varchar(64) not null comment '负责人姓名',
    phone         varchar(32) null comment '短信手机号',
    mp_openid     varchar(128) null comment '公众号openid',
    wecom_userid  varchar(128) null comment '企微成员userid',
    channels      varchar(200) not null default 'WECOM' comment 'WECOM/WECHAT_MP/SMS多选',
    status        char(1) not null default '0' comment '0启用 1停用',
    create_time   datetime null,
    update_time   datetime null,
    key idx_qrr_tenant_status (tenant_id, status)
) engine=innodb default charset=utf8mb4 comment='风险通知负责人';

create table qrcode_risk_event (
    id               bigint auto_increment primary key,
    tenant_id        varchar(20) not null,
    code_id          bigint not null,
    cycle_id         bigint not null,
    unique_value     varchar(64) not null,
    staff_id         bigint null,
    staff_name       varchar(64) null,
    merchant_id      bigint null,
    merchant_name    varchar(128) null,
    store_id         bigint null,
    store_name       varchar(128) null,
    order_id         bigint null,
    order_no         varchar(64) null,
    return_id        bigint not null,
    return_no        varchar(64) null,
    payment_id       bigint null,
    reward_amount_fen int null,
    occurred_time    datetime not null comment '退货发生时间',
    code_alert_id    bigint null,
    staff_alert_id   bigint null,
    store_alert_id   bigint null,
    create_time      datetime null,
    unique key uk_qre_cycle (cycle_id),
    key idx_qre_code_time (tenant_id, code_id, occurred_time),
    key idx_qre_staff_time (tenant_id, staff_id, occurred_time),
    key idx_qre_store_time (tenant_id, store_id, occurred_time),
    key idx_qre_return (return_id)
) engine=innodb default charset=utf8mb4 comment='成功领奖后退货风险事件';

create table qrcode_risk_alert (
    id                    bigint auto_increment primary key,
    tenant_id             varchar(20) not null,
    type                  varchar(16) not null comment 'CODE/STAFF/STORE',
    target_id             bigint not null,
    target_name           varchar(128) null,
    status                varchar(16) not null default 'OPEN' comment 'OPEN/RELEASED',
    open_key              varchar(120) null comment 'OPEN时唯一，解除置空',
    threshold_count       int not null,
    trigger_count         int not null,
    window_start          datetime null,
    actions               varchar(200) not null,
    notify_channels       varchar(200) not null,
    first_notify_time     datetime null,
    last_notify_time      datetime null,
    sms_escalated_time    datetime null,
    read_time             datetime null,
    release_time          datetime null,
    release_reason        varchar(500) null,
    release_source        varchar(16) null comment 'ADMIN/LINK',
    release_operator_id   bigint null,
    release_operator_name varchar(64) null,
    release_ip            varchar(64) null,
    release_user_agent    varchar(500) null,
    token_hash            char(64) null,
    token_expire_time     datetime null,
    token_used_time       datetime null,
    create_time           datetime null,
    update_time           datetime null,
    unique key uk_qra_open_key (open_key),
    unique key uk_qra_token_hash (token_hash),
    key idx_qra_tenant_status (tenant_id, status, create_time),
    key idx_qra_type_target (tenant_id, type, target_id, create_time),
    key idx_qra_notify (status, first_notify_time, sms_escalated_time)
) engine=innodb default charset=utf8mb4 comment='售后风险预警';

create table qrcode_risk_action (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    alert_id       bigint not null,
    event_id       bigint null,
    action         varchar(32) not null comment 'CREATE/APPEND/NOTIFY/RELEASE/LINK/VIEW',
    detail         varchar(1000) null,
    operator_type  varchar(16) null comment 'SYSTEM/ADMIN/LINK',
    operator_id    bigint null,
    operator_name  varchar(64) null,
    ip             varchar(64) null,
    user_agent     varchar(500) null,
    create_time    datetime null,
    key idx_qraa_alert (tenant_id, alert_id, create_time)
) engine=innodb default charset=utf8mb4 comment='风险预警操作审计';

create table qrcode_risk_delivery (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    alert_id       bigint not null,
    recipient_id   bigint null,
    channel        varchar(20) not null comment 'WECOM/WECHAT_MP/SMS',
    target         varchar(160) null comment 'userid/openid/手机号',
    status         char(1) not null comment '0成功 1失败',
    error          varchar(500) null,
    escalation     char(1) not null default '0' comment '是否短信升级',
    create_time    datetime null,
    key idx_qrd_alert (tenant_id, alert_id, create_time)
) engine=innodb default charset=utf8mb4 comment='风险通知逐人逐通道投递';

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 9015, '风险中心', 9000, 15, 'risk', 'fawrs/risk/index', 1, 0,
       'C', '0', '0', 'fawrs:risk:list', 'warning', 1, now(), '异常退货预警、解冻与审计'
from dual where not exists (select 1 from sys_menu where menu_id = 9015);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901501, '风险处理', 9015, 1, '', null, 1, 0, 'F', '0', '0',
       'fawrs:risk:handle', '#', 1, now(), '解除预警和生成手机处理链接'
from dual where not exists (select 1 from sys_menu where menu_id = 901501);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901502, '风险规则配置', 9015, 2, '', null, 1, 0, 'F', '0', '0',
       'fawrs:risk:config', '#', 1, now(), '配置阈值、动作和通知升级'
from dual where not exists (select 1 from sys_menu where menu_id = 901502);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901503, '风险负责人管理', 9015, 3, '', null, 1, 0, 'F', '0', '0',
       'fawrs:risk:recipient', '#', 1, now(), '维护企微、公众号和短信负责人'
from dual where not exists (select 1 from sys_menu where menu_id = 901503);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',9015')
where package_id = 900001 and find_in_set('9015', menu_ids) = 0;
update sys_tenant_package
set menu_ids = concat(menu_ids, ',901501,901502,901503')
where package_id = 900001 and find_in_set('901501', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (select 9015 as menu_id union all select 901501 union all select 901502 union all select 901503) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = m.menu_id
  );

insert into fawrs_platform_config (config_key, config_value, remark, update_time)
select 'notify.tpl.risk_alert', '售后风险预警：{typeName} {targetName} 已触发 {count} 次异常退货，请及时处理。',
       '售后风险预警通知文案', now()
from dual where not exists (
    select 1 from fawrs_platform_config where config_key = 'notify.tpl.risk_alert'
);

insert into fawrs_platform_config (config_key, config_value, remark, update_time)
select 'notify.sms.tplcode.risk_alert', 'SMS_RISK_ALERT', '售后风险预警短信模板编码', now()
from dual where not exists (
    select 1 from fawrs_platform_config where config_key = 'notify.sms.tplcode.risk_alert'
);

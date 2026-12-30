-- V43 统一通知中心：主体收件箱、接收人、小程序订阅、企微群机器人。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/notify-v43-preflight.sql。

alter table notify_log
    add column batch_no       varchar(64)   null comment '同一业务事件的投递批次号' after id,
    add column principal_type varchar(20)   null comment '主体类型 SYS_USER/SALESPERSON/STORE/MERCHANT' after target,
    add column principal_id   bigint        null comment '主体ID' after principal_type,
    add column recipient_name varchar(64)   null comment '接收人名称快照' after principal_id,
    add column title          varchar(128)  null comment '通知标题' after recipient_name,
    add column content        varchar(2000) null comment '通知正文快照' after title,
    add column biz_type       varchar(40)   null comment '业务类型' after content,
    add column biz_id         varchar(64)   null comment '业务ID' after biz_type,
    add column link           varchar(500)  null comment '站内相对链接' after biz_id,
    add column read_time      datetime      null comment '站内消息已读时间' after link,
    add key idx_notify_principal (tenant_id, channel, principal_type, principal_id, read_time),
    add key idx_notify_batch (batch_no);

rename table qrcode_risk_recipient to notify_receiver;

alter table notify_receiver
    add column principal_type varchar(20)  null comment '绑定主体类型；手工外部联系人为空' after tenant_id,
    add column principal_id   bigint        null comment '绑定主体ID' after principal_type,
    add column scenes         varchar(500)  not null default 'risk_alert' comment '订阅场景，逗号分隔' after channels,
    add key idx_notify_receiver_principal (tenant_id, principal_type, principal_id);

update notify_receiver set scenes = 'risk_alert' where scenes is null or scenes = '';

create table notify_wx_binding (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20)  not null comment '租户id',
    principal_type varchar(20) not null comment '主体类型',
    principal_id  bigint       not null comment '主体ID',
    appid         varchar(32)  not null comment '小程序AppID',
    openid_cipher varchar(1000) not null comment 'openid密文',
    openid_hash   char(64)     not null comment 'openid SHA-256摘要',
    status        char(1)      not null default '0' comment '0有效 1停用',
    create_time   datetime     null,
    update_time   datetime     null,
    unique key uk_notify_wx_principal_app (tenant_id, principal_type, principal_id, appid),
    key idx_notify_wx_openid_hash (tenant_id, openid_hash)
) engine=innodb default charset=utf8mb4 comment='小程序通知身份绑定';

create table notify_subscribe_quota (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20)  not null comment '租户id',
    binding_id    bigint       not null comment '小程序绑定ID',
    scene         varchar(40)  not null comment '通知场景',
    template_id   varchar(128) not null default '' comment '订阅模板ID',
    remaining     int          not null default 0 comment '剩余可发送次数',
    create_time   datetime     null,
    update_time   datetime     null,
    unique key uk_notify_quota (tenant_id, binding_id, scene, template_id),
    key idx_notify_quota_binding (binding_id)
) engine=innodb default charset=utf8mb4 comment='小程序订阅消息配额';

create table notify_mp_template (
    id          bigint auto_increment primary key,
    tenant_id   varchar(20)  not null comment '租户id',
    scene       varchar(40)  not null comment '通知场景',
    template_id varchar(128) not null comment '微信订阅模板ID',
    page        varchar(200) null comment '点击跳转小程序页面',
    title_key   varchar(40)  null comment '标题关键词字段',
    content_key varchar(40)  null comment '正文关键词字段',
    time_key    varchar(40)  null comment '时间关键词字段',
    status      char(1)      not null default '0' comment '0启用 1停用',
    create_time datetime     null,
    update_time datetime     null,
    unique key uk_notify_mp_tpl_scene (tenant_id, scene)
) engine=innodb default charset=utf8mb4 comment='租户小程序订阅模板';

create table notify_bot (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20)   not null comment '租户id',
    name           varchar(64)   not null comment '机器人名称',
    webhook_cipher varchar(1000) not null comment 'Webhook密文',
    scenes         varchar(500)  not null default '' comment '自动通知场景，逗号分隔',
    status         char(1)       not null default '0' comment '0启用 1停用',
    create_time    datetime      null,
    update_time    datetime      null,
    key idx_notify_bot_tenant_status (tenant_id, status)
) engine=innodb default charset=utf8mb4 comment='企业微信群机器人';

update sys_menu
set menu_name = '通知中心', remark = '我的消息、发送记录、接收人、机器人与小程序模板'
where menu_id = 9011;

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901101, '通知发送', 9011, 1, '', null, 1, 0, 'F', '0', '0',
       'fawrs:notify:send', '#', 1, now(), '手动发送站内及外部通道通知'
from dual where not exists (select 1 from sys_menu where menu_id = 901101);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901102, '通知配置', 9011, 2, '', null, 1, 0, 'F', '0', '0',
       'fawrs:notify:config', '#', 1, now(), '维护接收人、群机器人和小程序模板'
from dual where not exists (select 1 from sys_menu where menu_id = 901102);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',901101')
where package_id = 900001 and find_in_set('901101', menu_ids) = 0;
update sys_tenant_package
set menu_ids = concat(menu_ids, ',901102')
where package_id = 900001 and find_in_set('901102', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (select 901101 as menu_id union all select 901102) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = m.menu_id
  );

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 901101
from sys_role r
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'ops'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = 901101
  );

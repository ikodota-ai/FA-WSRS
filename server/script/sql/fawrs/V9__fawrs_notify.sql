-- ----------------------------
-- FA-WSRS V9：通知体系（M5）通知日志/租户通知接收人 + 场景模板配置 + 菜单
-- ----------------------------

-- 通知日志（发送留痕；失败可后台重发；租户隔离，平台跨租户走 TenantHelper.ignore）
create table notify_log (
    id            bigint       auto_increment comment '主键',
    tenant_id     varchar(20)  not null       comment '租户id',
    scene         varchar(30)  not null       comment '场景(low_balance余额不足/recharge_success充值成功/arrears欠费)',
    channel       varchar(20)  not null       comment '通道(wechat_mp公众号模板消息/aliyun_sms阿里云短信)',
    target        varchar(128) not null       comment '触达对象(openid/手机号)',
    template_code varchar(64)   default null  comment '通道模板编码(短信模板码/公众号模板ID)',
    params        varchar(1024) default null  comment '模板变量JSON',
    status        char(1)      not null default '0' comment '状态(0成功 1失败)',
    error         varchar(500)  default null  comment '失败原因',
    retry_count   int          not null default 0 comment '重发次数',
    create_time   datetime                              comment '创建时间',
    update_time   datetime                              comment '更新时间',
    primary key (id),
    key idx_notify_tenant_date (tenant_id, create_time),
    key idx_notify_status (status, scene)
) engine = innodb comment = '通知发送日志';

-- 租户通知接收人（平台配置，租户可查看；无记录时回退 sys_tenant.contact_phone）
create table tenant_notify (
    id            bigint       auto_increment comment '主键',
    tenant_id     varchar(20)  not null       comment '租户id',
    notify_openid varchar(128)  default null  comment '公众号接收openid',
    notify_phone  varchar(20)   default null  comment '短信接收手机号',
    create_time   datetime                              comment '创建时间',
    update_time   datetime                              comment '更新时间',
    primary key (id),
    unique key uk_notify_tenant (tenant_id)
) engine = innodb comment = '租户通知接收人';

-- 场景文案模板（平台配置中心可调；{key} 占位符渲染）
insert into fawrs_platform_config (config_key, config_value, remark, update_time) values
('notify.tpl.low_balance', '余额不足提醒：当前余额 {balance} 件，已低于提醒阈值 {threshold} 件，请及时充值。', '余额不足通知文案', now()),
('notify.tpl.recharge_success', '充值成功：{packageName} 到账 {qty} 件，当前余额 {balance} 件。', '充值成功通知文案', now()),
('notify.tpl.arrears', '欠费提醒：当前余额 {balance} 件，已欠费，请尽快充值以免影响门店报单。', '欠费提醒通知文案', now()),
('notify.sms.tplcode.low_balance', 'SMS_LOW_BALANCE', '余额不足短信模板编码(阿里云)', now()),
('notify.sms.tplcode.recharge_success', 'SMS_RECHARGE_SUCCESS', '充值成功短信模板编码(阿里云)', now()),
('notify.sms.tplcode.arrears', 'SMS_ARREARS', '欠费提醒短信模板编码(阿里云)', now()),
('notify.mp.tplid.low_balance', '', '余额不足公众号模板ID(留空用文案拼装)', now()),
('notify.mp.tplid.recharge_success', '', '充值成功公众号模板ID', now()),
('notify.mp.tplid.arrears', '', '欠费提醒公众号模板ID', now());

-- 菜单：9108 平台-通知管理；9011 批发商-通知记录
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9108, '通知管理', 9100, 8, 'notify', 'fawrs/platform/notify', 1, 0, 'C', '0', '0', 'fawrs:platform:notify', 'message', 1, now(), '发送记录/失败重发/接收人配置'),
       (9011, '通知记录', 9000, 11, 'notify', 'fawrs/notify/index', 1, 0, 'C', '0', '0', 'fawrs:notify:list', 'bell', 1, now(), '本租户通知记录与接收人查看');

-- 批发商套餐与角色补授权（同 V8 9101 模式）
update sys_tenant_package set menu_ids = concat(menu_ids, ',9011') where package_id = 900001 and menu_ids not like '%9011%';
insert into sys_role_menu (role_id, menu_id) values (900001, 9011), (900002, 9011);

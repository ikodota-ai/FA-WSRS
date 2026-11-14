-- ----------------------------
-- FA-WSRS V7：计费体系（M3）计费账户/流水/计费参数/充值档位/支付订单/平台配置 + 菜单
-- ----------------------------

-- 计费账户（件数余额；每租户一户）
create table tenant_account (
    id          bigint      auto_increment comment '主键',
    tenant_id   varchar(20) not null       comment '租户id',
    balance     int         not null default 0 comment '件数余额',
    version     int         not null default 0 comment '乐观锁版本号',
    create_time datetime                             comment '创建时间',
    update_time datetime                             comment '更新时间',
    primary key (id),
    unique key uk_account_tenant (tenant_id)
) engine = innodb comment = '租户计费账户';

-- 计费流水（余额快照单事务；幂等键唯一）
create table billing_flow (
    id            bigint      auto_increment comment '主键',
    tenant_id     varchar(20) not null       comment '租户id',
    request_id    varchar(64) not null       comment '幂等键(业务侧唯一)',
    biz_type      varchar(20) not null       comment '业务类型(sale销售扣费/return退货退回/recharge_online在线充值/recharge_manual手动充值/recharge_factory厂家代充)',
    biz_no        varchar(40)  default null  comment '关联单号',
    change_qty    int         not null       comment '变动件数(扣为负/增为正)',
    balance_after int         not null       comment '变动后余额快照',
    operator      varchar(64)  default null  comment '操作人(手动充值审计)',
    remark        varchar(255) default null  comment '备注',
    create_time   datetime                             comment '创建时间',
    primary key (id),
    unique key uk_flow_tenant_request (tenant_id, request_id),
    key idx_flow_tenant_date (tenant_id, create_time),
    key idx_flow_biz (tenant_id, biz_type, biz_no)
) engine = innodb comment = '计费流水';

-- 租户计费参数（平台代管，覆盖平台默认值；提醒阈值租户可在平台范围内自调）
create table tenant_billing_config (
    id                 bigint        auto_increment comment '主键',
    tenant_id          varchar(20)   not null       comment '租户id',
    price_per_item     decimal(10,4) not null default 0.0500 comment '单价(元/件，展示用)',
    overdraft_limit    int           not null default 0 comment '欠费额度(件)',
    block_on_overdraft char(1)       not null default '0' comment '欠费拦截开关(0只提醒不中断)',
    alert_threshold    int           not null default 100 comment '余额提醒阈值(件)',
    factory_id         bigint         default null  comment '关联厂家id(有厂家时由厂家代付)',
    create_time        datetime                               comment '创建时间',
    update_time        datetime                               comment '更新时间',
    primary key (id),
    unique key uk_tbc_tenant (tenant_id)
) engine = innodb comment = '租户计费参数';

-- 平台配置（键值；计费默认值/阈值可调范围等）
create table fawrs_platform_config (
    config_key   varchar(64)  not null      comment '配置键',
    config_value varchar(512)  default null comment '配置值',
    remark       varchar(255)  default null comment '说明',
    update_time  datetime                             comment '更新时间',
    primary key (config_key)
) engine = innodb comment = 'FA-WSRS 平台配置';

insert into fawrs_platform_config (config_key, config_value, remark, update_time) values
('billing.default.price_per_item', '0.05', '计费默认单价(元/件)', now()),
('billing.default.overdraft_limit', '0', '默认欠费额度(件)', now()),
('billing.default.block_on_overdraft', '0', '默认欠费拦截开关(0只提醒不中断)', now()),
('billing.default.alert_threshold', '100', '默认余额提醒阈值(件)', now()),
('billing.threshold.min', '50', '阈值租户自调下限(件)', now()),
('billing.threshold.max', '500', '阈值租户自调上限(件)', now()),
('billing.notify.template.sms', 'SMS_LOW_BALANCE', '余额不足短信模板编码', now());

-- 充值档位（买 X 件送 Y 件；平台统一维护）
create table recharge_package (
    id          bigint        auto_increment comment '主键',
    name        varchar(64)   not null       comment '档位名称',
    buy_qty     int           not null       comment '购买件数',
    gift_qty    int           not null default 0 comment '赠送件数',
    price       decimal(10,2) not null       comment '售价(元)',
    sort        int           not null default 0 comment '排序',
    status      char(1)       not null default '0' comment '状态(0上架/1下架)',
    create_time datetime                               comment '创建时间',
    update_time datetime                               comment '更新时间',
    primary key (id)
) engine = innodb comment = '充值档位';

insert into recharge_package (name, buy_qty, gift_qty, price, sort, status, create_time) values
('体验包', 1000, 100, 50.00, 1, '0', now()),
('标准包', 5000, 800, 240.00, 2, '0', now()),
('批量包', 20000, 5000, 900.00, 3, '0', now());

-- 支付订单（Native 扫码充值；微信单号唯一做到账幂等）
create table pay_order (
    id             bigint      auto_increment comment '主键',
    tenant_id      varchar(20) not null       comment '租户id',
    order_no       varchar(40) not null       comment '支付单号',
    package_id     bigint     not null       comment '档位id(快照)',
    package_name   varchar(64) not null       comment '档位名称快照',
    buy_qty        int         not null       comment '购买件数',
    gift_qty       int         not null default 0 comment '赠送件数',
    amount         int         not null       comment '金额(分)',
    payer_type     varchar(10) not null default 'tenant' comment '付款方(tenant租户自付/factory厂家代付)',
    status         varchar(10) not null default 'pending' comment '状态(pending待支付/paid已支付/closed已关闭)',
    transaction_id varchar(64)  default null  comment '微信支付单号(到账幂等)',
    code_url       varchar(255) default null  comment 'Native 二维码链接',
    paid_time      datetime     default null  comment '支付完成时间',
    create_time    datetime                             comment '创建时间',
    update_time    datetime                             comment '更新时间',
    primary key (id),
    unique key uk_pay_order_no (order_no),
    unique key uk_pay_transaction (transaction_id),
    key idx_pay_tenant_date (tenant_id, create_time)
) engine = innodb comment = '支付订单';

-- 菜单：批发商-计费充值（挂批发业务目录）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9009, '计费充值', 9000, 9, 'billing', 'fawrs/billing/index', 1, 0, 'C', '0', '0', 'fawrs:billing:list', 'money', 1, now(), '');
update sys_tenant_package set menu_ids = concat(menu_ids, ',9009') where package_id = 900001 and menu_ids not like '%9009%';
insert into sys_role_menu (role_id, menu_id) values (900001, 9009), (900002, 9009);

-- 菜单：平台运营目录（总后台；000000 超级管理员可见全部菜单）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9100, '平台运营', 0, 90, 'platform', null, 1, 0, 'M', '0', '0', '', 'peoples', 1, now(), 'FA-WSRS 总后台'),
       (9101, '租户计费', 9100, 1, 'tenant-billing', 'fawrs/platform/tenantBilling', 1, 0, 'C', '0', '0', 'fawrs:platform:tenantBilling', 'money', 1, now(), '开户联动/计费参数/手动充值'),
       (9102, '充值档位', 9100, 2, 'package', 'fawrs/platform/package', 1, 0, 'C', '0', '0', 'fawrs:platform:package', 'card', 1, now(), ''),
       (9103, '支付订单', 9100, 3, 'pay-order', 'fawrs/platform/payOrder', 1, 0, 'C', '0', '0', 'fawrs:platform:payOrder', 'order', 1, now(), ''),
       (9104, '计费流水', 9100, 4, 'flow', 'fawrs/platform/flow', 1, 0, 'C', '0', '0', 'fawrs:platform:flow', 'list', 1, now(), ''),
       (9105, '运营报表', 9100, 5, 'ops', 'fawrs/platform/ops', 1, 0, 'C', '0', '0', 'fawrs:platform:ops', 'chart', 1, now(), ''),
       (9106, '平台配置中心', 9100, 6, 'config', 'fawrs/platform/config', 1, 0, 'C', '0', '0', 'fawrs:platform:config', 'edit', 1, now(), '');

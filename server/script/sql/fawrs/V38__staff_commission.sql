-- V38 店员佣金、追回与独立付款单。MySQL 5.7；执行前运行 deploy/commission-v38-preflight.sql。
-- 只对上线后的新销售周期计提，不回填历史订单。

create table staff_commission_config (
    id              bigint auto_increment primary key,
    tenant_id       varchar(20) not null,
    enabled         char(1) not null default '0' comment '0停用 1启用',
    rate            decimal(5,2) not null default 5.00 comment '百分比，如5.00',
    settle_days     int not null default 7 comment '账期天数',
    channels        varchar(200) not null default 'OFFLINE_WECHAT' comment 'WX_TRANSFER/OFFLINE_WECHAT/OFFLINE_ALIPAY/OFFLINE_BANK/OFFLINE_CASH',
    wx_scene_id     varchar(64) null comment '店员佣金独立转账场景ID',
    wx_scene_report text null comment '可选场景报备JSON',
    create_time     datetime null,
    update_time     datetime null,
    unique key uk_scc_tenant (tenant_id)
) engine=innodb default charset=utf8mb4 comment='店员佣金租户配置';

create table staff_commission_record (
    id                    bigint auto_increment primary key,
    tenant_id             varchar(20) not null,
    cycle_id              bigint not null comment '销售周期，一个周期最多一条正向佣金',
    code_id               bigint null,
    unique_value          varchar(64) null,
    order_id              bigint not null,
    order_item_id         bigint not null,
    order_no              varchar(64) null,
    return_id             bigint null,
    return_time           datetime null,
    salesperson_id        bigint null,
    salesperson_name      varchar(64) null,
    merchant_id           bigint null,
    merchant_name         varchar(128) null,
    store_id              bigint null,
    store_name            varchar(128) null,
    product_code          varchar(64) null,
    product_name          varchar(128) null,
    color_name            varchar(64) null,
    size_name             varchar(64) null,
    barcode               varchar(64) null,
    tag_price             decimal(12,2) not null default 0.00,
    rate                  decimal(5,2) not null,
    amount_fen            int not null comment '应计佣金，分',
    deducted_fen          int not null default 0 comment '已用于追回抵扣的金额',
    status                varchar(16) not null comment 'PENDING/AVAILABLE/FROZEN/PAYING/PAID/CANCELLED',
    expected_settle_time  datetime null,
    available_time        datetime null,
    status_reason         varchar(500) null,
    payout_order_id       bigint null,
    paid_time             datetime null,
    cancel_time           datetime null,
    cancel_reason         varchar(500) null,
    create_time           datetime null,
    update_time           datetime null,
    unique key uk_scr_cycle (cycle_id),
    key idx_scr_tenant_staff_status (tenant_id, salesperson_id, status, expected_settle_time),
    key idx_scr_order (tenant_id, order_id),
    key idx_scr_payout (payout_order_id),
    key idx_scr_return (return_id)
) engine=innodb default charset=utf8mb4 comment='店员佣金正向台账';

create table staff_commission_recovery (
    id                 bigint auto_increment primary key,
    tenant_id          varchar(20) not null,
    commission_id      bigint not null comment '原已付佣金',
    cycle_id           bigint not null,
    salesperson_id     bigint not null,
    return_id          bigint null,
    amount_fen         int not null comment '应追回金额',
    recovered_fen      int not null default 0,
    outstanding_fen    int not null,
    status             varchar(16) not null default 'OPEN' comment 'OPEN/PARTIAL/SETTLED',
    create_time        datetime null,
    update_time        datetime null,
    unique key uk_scr_recovery_commission (commission_id),
    key idx_scr_recovery_staff (tenant_id, salesperson_id, status)
) engine=innodb default charset=utf8mb4 comment='付款后退货产生的待追回佣金';

create table staff_commission_deduction (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    recovery_id    bigint not null,
    commission_id  bigint null comment '自动抵扣的新佣金；线下收回为空',
    salesperson_id bigint not null,
    type           varchar(16) not null comment 'AUTO/OFFLINE',
    amount_fen     int not null,
    request_no     varchar(64) null comment '线下登记幂等号',
    transaction_no varchar(128) null,
    voucher_url    varchar(500) null,
    remark         varchar(500) null,
    operator_id    bigint null,
    operator_name  varchar(64) null,
    create_time    datetime null,
    unique key uk_scd_recovery_commission (recovery_id, commission_id),
    unique key uk_scd_request (tenant_id, request_no),
    key idx_scd_staff (tenant_id, salesperson_id, create_time)
) engine=innodb default charset=utf8mb4 comment='佣金追回与抵扣明细';

create table staff_payout_order (
    id                 bigint auto_increment primary key,
    tenant_id          varchar(20) not null,
    payout_no          varchar(64) not null comment '全局唯一商户付款单号，SP前缀',
    request_no         varchar(64) not null comment '操作员请求幂等号',
    salesperson_id     bigint not null,
    salesperson_name   varchar(64) null,
    channel            varchar(24) not null comment 'WX_TRANSFER/OFFLINE_WECHAT/OFFLINE_ALIPAY/OFFLINE_BANK/OFFLINE_CASH',
    amount_fen         int not null,
    status             varchar(16) not null comment 'CREATED/PROCESSING/UNKNOWN/SUCCESS/FAILED',
    receive_binding_id bigint null,
    appid              varchar(64) null,
    mch_id             varchar(32) null,
    channel_order_no   varchar(128) null,
    fail_code          varchar(64) null,
    fail_reason        varchar(500) null,
    query_count        int not null default 0,
    last_query_time    datetime null,
    next_query_time    datetime null,
    request_time       datetime null,
    success_time       datetime null,
    transaction_no     varchar(128) null comment '线下流水号',
    voucher_url        varchar(500) null,
    operator_id        bigint null,
    operator_name      varchar(64) null,
    remark             varchar(500) null,
    create_time        datetime null,
    update_time        datetime null,
    unique key uk_spo_no (payout_no),
    unique key uk_spo_tenant_request (tenant_id, request_no),
    key idx_spo_staff (tenant_id, salesperson_id, create_time),
    key idx_spo_status_query (status, next_query_time)
) engine=innodb default charset=utf8mb4 comment='店员佣金付款单';

create table staff_payout_item (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20) not null,
    payout_id     bigint not null,
    commission_id bigint not null,
    amount_fen    int not null,
    create_time   datetime null,
    unique key uk_spi_payout_commission (payout_id, commission_id),
    key idx_spi_commission (commission_id),
    key idx_spi_payout (payout_id)
) engine=innodb default charset=utf8mb4 comment='付款单佣金明细';

create table staff_receive_binding (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20) not null,
    salesperson_id bigint not null,
    appid         varchar(64) not null,
    openid_cipher varchar(512) not null,
    openid_hash   char(64) not null,
    status        varchar(16) not null default 'BOUND' comment 'BOUND/UNBOUND',
    bind_source   varchar(24) not null default 'MINI_PROGRAM',
    bind_time     datetime null,
    unbind_time   datetime null,
    create_time   datetime null,
    update_time   datetime null,
    unique key uk_srb_staff_app (tenant_id, salesperson_id, appid),
    unique key uk_srb_openid (tenant_id, appid, openid_hash),
    key idx_srb_staff (salesperson_id, status)
) engine=innodb default charset=utf8mb4 comment='店员微信收款身份绑定';

create table staff_payout_event (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    event_id       varchar(64) not null,
    payout_no      varchar(64) not null,
    event_type     varchar(64) null,
    channel_status varchar(40) null,
    process_status varchar(16) not null default 'RECEIVED',
    create_time    datetime null,
    update_time    datetime null,
    unique key uk_spe_event (tenant_id, event_id),
    key idx_spe_payout (payout_no)
) engine=innodb default charset=utf8mb4 comment='店员转账回调事件幂等';

create table staff_payout_audit (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20) not null,
    payout_id     bigint not null,
    action        varchar(32) not null,
    detail        varchar(1000) null,
    operator_id   bigint null,
    operator_name varchar(64) null,
    create_time   datetime null,
    key idx_spa_payout (tenant_id, payout_id, create_time)
) engine=innodb default charset=utf8mb4 comment='佣金付款操作审计';

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 9016, '佣金中心', 9000, 16, 'commission', 'fawrs/commission/index', 1, 0,
       'C', '0', '0', 'fawrs:commission:list', 'money', 1, now(), '店员佣金、追回与付款'
from dual where not exists (select 1 from sys_menu where menu_id = 9016);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901601, '佣金台账查询', 9016, 1, '', null, 1, 0, 'F', '0', '0',
       'fawrs:commission:list', '#', 1, now(), '查询佣金、追回和付款记录'
from dual where not exists (select 1 from sys_menu where menu_id = 901601);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901602, '佣金配置', 9016, 2, '', null, 1, 0, 'F', '0', '0',
       'fawrs:commission:config', '#', 1, now(), '配置比例、账期、通道和转账场景'
from dual where not exists (select 1 from sys_menu where menu_id = 901602);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901603, '佣金付款与追回', 9016, 3, '', null, 1, 0, 'F', '0', '0',
       'fawrs:commission:payout', '#', 1, now(), '发起付款、登记线下付款和追回'
from dual where not exists (select 1 from sys_menu where menu_id = 901603);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901604, '佣金导出', 9016, 4, '', null, 1, 0, 'F', '0', '0',
       'fawrs:commission:export', '#', 1, now(), '导出佣金台账'
from dual where not exists (select 1 from sys_menu where menu_id = 901604);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',9016')
where package_id = 900001 and find_in_set('9016', menu_ids) = 0;
update sys_tenant_package
set menu_ids = concat(menu_ids, ',901601,901602,901603,901604')
where package_id = 900001 and find_in_set('901601', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (
    select 9016 as menu_id union all select 901601 union all select 901602
    union all select 901603 union all select 901604
) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = m.menu_id
  );

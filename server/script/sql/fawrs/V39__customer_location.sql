-- V39 顾客领奖定位记录与活动策略；MySQL 5.7。
-- 执行前运行 deploy/location-v39-preflight.sql；本迁移不是幂等脚本。

alter table qrcode_activity
    add column location_policy varchar(16) not null default 'BEST_EFFORT'
        comment '顾客定位策略 DISABLED/BEST_EFFORT/REQUIRED' after wecom_staff_check;

create table qrcode_location_record (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    code_id        bigint not null,
    cycle_id       bigint null,
    activity_id    bigint null,
    bind_id        bigint null,
    customer_id    bigint null,
    scan_log_id    bigint null,
    purpose        varchar(16) not null default 'CLAIM' comment '用途，当前固定 CLAIM',
    status         varchar(16) not null comment 'AUTHORIZED/DENIED/TIMEOUT/UNSUPPORTED',
    latitude       decimal(10,3) null comment '降精度纬度，最多3位小数',
    longitude      decimal(11,3) null comment '降精度经度，最多3位小数',
    accuracy_m     int null comment '定位精度，米',
    location_time  datetime null comment '服务端接收定位时间',
    ip             varchar(64) null,
    user_agent     varchar(500) null,
    fail_reason    varchar(500) null,
    create_time    datetime null,
    key idx_qlr_code (tenant_id, code_id, create_time),
    key idx_qlr_claim_check (tenant_id, cycle_id, bind_id, status, create_time),
    key idx_qlr_customer (tenant_id, customer_id, create_time),
    key idx_qlr_retention (create_time)
) engine=innodb default charset=utf8mb4 comment='顾客领奖定位与授权失败记录';

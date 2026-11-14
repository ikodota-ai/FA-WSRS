-- V14 一物一码（活码）营销体系域建模（M11-11.2，PRD §18.4）
-- ① qrcode_activity 活动（领奖时间窗/红包规则JSON/预算/商家范围/溯源开关）
-- ② qrcode_batch 批次（Excel 导入留痕：批次号名称/源文件/成败计数/失败明细）
-- ③ qrcode_unique_code 唯一码（唯一值=条码+顺序号，全表 uk；状态机 0未上报/1已上报/2已领奖）
-- ④ qrcode_scan_log 扫码记录（正常+异常全留痕）
-- ⑤ qrcode_claim_log 领取记录（success_uk 应用层防重键：成功=唯一值，失败=F+随机串 → 同码成功态仅一条）
-- ⑥ qrcode_secret 企业级 HMAC 密钥（AES 加密存储，可轮换）
-- 均带 tenant_id 走租户拦截器。新装按 V1→V14 顺序执行即可，存量库执行本文件完成迁移。

-- 1) 活码活动
create table qrcode_activity (
    id               bigint       auto_increment comment '主键',
    tenant_id        varchar(20)  not null       comment '租户id（行属主企业）',
    name             varchar(100) not null       comment '活动名称',
    status           varchar(1)   not null default '0' comment '状态（0草稿/1启用/2停用/3结束）',
    claim_start_time datetime     null           comment '领奖开始时间',
    claim_end_time   datetime     null           comment '领奖结束时间',
    reward_rule      varchar(500) not null       comment '红包规则JSON（type=fixed金额amountFen / type=random区间minFen~maxFen）',
    per_user_limit   int          not null default 1 comment '每用户每活动限领次数',
    budget_limit_fen bigint       not null default 0 comment '预算上限（分，0=不限）',
    budget_used_fen  bigint       not null default 0 comment '已发放累计（分，发放时原子累加）',
    merchant_scope   varchar(500) null           comment '适用商家（空=名下全部；否则商家id逗号分隔）',
    trace_config     varchar(500) null           comment '溯源展示开关JSON（brand/merchant/store/reportTime）',
    remark           varchar(500) null           comment '备注',
    create_by        bigint       null           comment '创建者',
    create_time      datetime     null           comment '创建时间',
    update_by        bigint       null           comment '更新者',
    update_time      datetime     null           comment '更新时间',
    del_flag         char(1)      default '0'    comment '删除标志（0存在/2删除）',
    primary key (id),
    key idx_qa_tenant_status (tenant_id, status)
) engine = innodb comment = '活码活动';

-- 2) 活码批次
create table qrcode_batch (
    id           bigint       auto_increment comment '主键',
    tenant_id    varchar(20)  not null       comment '租户id（行属主企业）',
    activity_id  bigint       not null       comment '所属活动',
    batch_name   varchar(100) not null       comment '批次号名称（Excel 导入列）',
    source_file  varchar(255) null           comment '源文件名',
    total_rows   int          not null default 0 comment '总行数',
    success_rows int          not null default 0 comment '成功数',
    fail_rows    int          not null default 0 comment '失败数',
    fail_detail  text         null           comment '失败明细JSON（行号+原因）',
    create_by    bigint       null           comment '创建者（操作人）',
    create_time  datetime     null           comment '创建时间',
    primary key (id),
    key idx_qb_tenant_activity (tenant_id, activity_id)
) engine = innodb comment = '活码批次';

-- 3) 活码唯一码
create table qrcode_unique_code (
    id              bigint      auto_increment comment '主键',
    tenant_id       varchar(20) not null       comment '租户id（行属主企业）',
    unique_value    varchar(64) not null       comment '唯一值=条码+顺序号（全表唯一，防伪锚点）',
    barcode         varchar(64) not null       comment '商品条码',
    seq_num         bigint      not null       comment '顺序号（数值，续排取 max+1）',
    seq_len         int         not null       comment '序号定长（超位自动扩位后的实际长度）',
    activity_id     bigint      not null       comment '所属活动',
    batch_id        bigint      not null       comment '所属批次',
    status          varchar(1)  not null default '0' comment '状态（0未上报/1已上报/2已领奖）',
    report_order_no varchar(64) null           comment '上报销售单号',
    report_time     datetime    null           comment '上报时间',
    claim_user      varchar(128) null          comment '领奖人标识（脱敏）',
    claim_amount    int          null          comment '领奖金额（分）',
    claim_time      datetime     null          comment '领奖时间',
    create_time     datetime     null          comment '创建时间',
    update_time     datetime     null          comment '更新时间',
    primary key (id),
    unique key uk_quc_value (unique_value),
    key idx_quc_tenant_barcode (tenant_id, barcode),
    key idx_quc_tenant_activity (tenant_id, activity_id, status),
    key idx_quc_batch (batch_id)
) engine = innodb comment = '活码唯一码';

-- 4) 活码扫码记录
create table qrcode_scan_log (
    id           bigint       auto_increment comment '主键',
    tenant_id    varchar(20)  not null       comment '租户id（行属主企业；非法码能定位活动归属时填该租户，否则填解析上下文租户）',
    code_id      bigint       null           comment '匹配的唯一码id（非法码为空）',
    unique_value varchar(64)  null           comment '唯一值（解析成功时）',
    raw_value    varchar(500) null           comment '扫码原始串',
    scene        varchar(20)  not null       comment '场景（store_report门店报销售/claim顾客领奖页）',
    result       varchar(10)  not null       comment '结果（normal正常/abnormal异常）',
    reason       varchar(200) null           comment '异常原因（非法sign/状态不符/时间窗等）',
    scanner_type varchar(20)  not null       comment '扫码人类型（staff店员/anonymous匿名/wework企微用户）',
    scanner_id   varchar(64)  null           comment '扫码人标识（店员id/企微external_userid脱敏）',
    ip           varchar(64)  null           comment '来源IP',
    user_agent   varchar(500) null           comment 'UA',
    create_time  datetime     null           comment '扫码时间',
    primary key (id),
    key idx_qsl_tenant_time (tenant_id, create_time),
    key idx_qsl_code (code_id)
) engine = innodb comment = '活码扫码记录';

-- 5) 活码领取记录
create table qrcode_claim_log (
    id               bigint       auto_increment comment '主键',
    tenant_id        varchar(20)  not null       comment '租户id（行属主企业）',
    code_id          bigint       not null       comment '唯一码id',
    unique_value     varchar(64)  not null       comment '唯一值',
    activity_id      bigint       not null       comment '所属活动',
    external_userid  varchar(128) null           comment '企微 external_userid（脱敏）',
    amount_fen       int          not null       comment '金额（分）',
    channel          varchar(20)  not null       comment '发放通道（wework_redpack企微红包/wx_transfer商家转账/mock）',
    channel_order_no varchar(128) null           comment '通道单号',
    status           varchar(1)   not null       comment '状态（0成功/1失败）',
    fail_reason      varchar(255) null           comment '失败原因',
    success_uk       varchar(80)  not null       comment '成功防重键（成功=唯一值；失败=F+随机串，应用层生成）',
    create_time      datetime     null           comment '领取时间',
    primary key (id),
    unique key uk_qcl_success (success_uk),
    key idx_qcl_tenant_activity (tenant_id, activity_id),
    key idx_qcl_code (code_id)
) engine = innodb comment = '活码领取记录';

-- 6) 企业活码 HMAC 密钥
create table qrcode_secret (
    id          bigint      auto_increment comment '主键',
    tenant_id   varchar(20) not null       comment '租户id（行属主企业）',
    secret_enc  varchar(255) not null      comment 'HMAC 密钥（AES 加密存储，不落明文）',
    version     int         not null default 1 comment '密钥版本（轮换+1）',
    status      varchar(1)  not null default '0' comment '状态（0正常/1停用）',
    create_by   bigint      null           comment '创建者',
    create_time datetime    null           comment '创建时间',
    update_time datetime    null           comment '更新时间',
    primary key (id),
    unique key uk_qs_tenant (tenant_id)
) engine = innodb comment = '企业活码HMAC密钥';

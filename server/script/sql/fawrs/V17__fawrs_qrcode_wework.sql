-- V17 领奖落地 H5（M11-11.5，PRD §18.7）
-- ① qrcode_wework_bind 活码企微绑定：顾客添加企业微信回调留痕（唯一码 ↔ external_userid）。
--    无 uk：同码可被多个企微联系人添加（转发场景），领奖四重校验+限领兜底防重。
-- ② qrcode_claim_log 放宽 amount_fen/channel 可空：失败留痕无金额/通道（V14 误 NOT NULL，
--    MP insert 策略 NOT_NULL 跳过 null 字段会触发 doesn't have a default value）。
-- 带 tenant_id 走租户拦截器。新装按 V1→V17 顺序执行即可，存量库执行本文件完成迁移。

alter table qrcode_claim_log modify amount_fen int null comment '金额（分）';
alter table qrcode_claim_log modify channel varchar(20) null comment '发放通道（wework_redpack企微红包/wx_transfer商家转账/mock）';

create table qrcode_wework_bind (
    id              bigint      auto_increment comment '主键',
    tenant_id       varchar(20) not null       comment '租户id（行属主企业）',
    code_id         bigint      not null       comment '唯一码id',
    unique_value    varchar(64) not null       comment '唯一值（冗余便于排查）',
    external_userid varchar(64) not null       comment '企微外部联系人id',
    create_time     datetime    null           comment '创建时间',
    primary key (id),
    key idx_qwb_code (code_id),
    key idx_qwb_tenant_user (tenant_id, external_userid)
) engine = innodb comment = '活码企微绑定（加企微回调留痕）';

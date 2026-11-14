-- V16 活码扫码上报（M11-11.4，PRD §18.6）
-- sale_order_qrcode 销售单-活码关联：提交销售整单唯一码翻「已上报」时落关联；
-- 取消/作废/退货按明细回滚（已领奖码不动，状态机无回滚边）。
-- 无 uk：同一码回滚后可随新单再次上报（不同 order_id 各留一行历史）。
-- 带 tenant_id 走租户拦截器。新装按 V1→V16 顺序执行即可，存量库执行本文件完成迁移。

create table sale_order_qrcode (
    id           bigint      auto_increment comment '主键',
    tenant_id    varchar(20) not null       comment '租户id（行属主企业）',
    order_id     bigint      not null       comment '销售单id',
    item_id      bigint      not null       comment '销售明细id',
    code_id      bigint      not null       comment '唯一码id',
    unique_value varchar(64) not null       comment '唯一值（冗余便于排查）',
    create_time  datetime    null           comment '创建时间',
    primary key (id),
    key idx_soq_order (order_id),
    key idx_soq_item (item_id),
    key idx_soq_code (code_id)
) engine = innodb comment = '销售单-活码关联';

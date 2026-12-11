alter table qrcode_activity
    add column claim_enabled char(1) not null default '1' comment '是否启用领奖（0否/1是）' after status,
    modify column reward_rule varchar(500) null comment '红包规则JSON（claim_enabled=0时为空）';

alter table qrcode_batch
    add column trace_enabled char(1) not null default '1' comment '是否生成溯源码（0否/1是）' after generate_mode,
    add column item_enabled char(1) not null default '0' comment '是否生成企业单件码（0否/1是）' after trace_enabled;

alter table qrcode_batch_item
    modify column seq_start bigint null comment '溯源全局序号起（仅单件码为空）',
    modify column seq_end bigint null comment '溯源全局序号止（仅单件码为空）',
    modify column seq_len int null comment '溯源序号长度（仅单件码为空）',
    add column item_seq_start bigint null comment '企业条码序号起' after seq_len,
    add column item_seq_end bigint null comment '企业条码序号止' after item_seq_start,
    add column item_seq_len int null comment '单件码序号长度' after item_seq_end;

alter table qrcode_unique_code
    modify column unique_value varchar(64) null comment '平台溯源码（仅单件码时为空，全表唯一）',
    modify column seq_num bigint null comment '平台溯源全局序号（仅单件码为空）',
    modify column seq_len int null comment '溯源序号实际长度（仅单件码为空）',
    add column item_code varchar(96) null comment '企业单件码（企业内唯一）' after barcode,
    add column item_seq_num bigint null comment '企业条码序号' after item_code,
    add column item_seq_len int null comment '单件码序号实际长度' after item_seq_num,
    add unique key uk_quc_tenant_item (tenant_id, item_code),
    add key idx_quc_tenant_item_barcode (tenant_id, barcode, item_seq_num);

create table qrcode_item_sequence (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20) not null comment '企业租户号',
    barcode       varchar(64) not null comment '商品条码',
    current_value bigint      not null default 0 comment '当前已分配最大序号',
    update_time   datetime    null,
    unique key uk_qis_tenant_barcode (tenant_id, barcode)
) engine = innodb comment = '企业+商品条码单件码发号序列';

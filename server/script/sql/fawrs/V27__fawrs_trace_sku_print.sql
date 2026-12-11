-- V27 系统溯源码关联 SKU、全局发号、批次商品快照与单列标签模板。

create table qrcode_trace_sequence (
    id            tinyint      not null primary key,
    current_value bigint       not null default 0,
    update_time   datetime     null
) engine = innodb comment = '全平台溯源码发号序列';

insert into qrcode_trace_sequence(id, current_value, update_time) values (1, 0, now());

alter table qrcode_unique_code
    add column product_id    bigint null comment '商品id（新码必填）' after barcode,
    add column sku_id        bigint null comment 'SKU id（新码必填）' after product_id,
    add column batch_item_id bigint null comment '批次SKU行id' after sku_id,
    add key idx_quc_sku_status (tenant_id, sku_id, status),
    add key idx_quc_batch_item (batch_item_id);

alter table qrcode_batch
    add column generate_mode  varchar(10) not null default 'excel' comment '生成方式（excel/sku）' after source_file,
    add column total_quantity int not null default 0 comment '生成溯源码总数量' after total_rows;

create table qrcode_batch_item (
    id               bigint       auto_increment primary key,
    tenant_id        varchar(20)  not null,
    batch_id         bigint       not null,
    activity_id      bigint       not null,
    product_id       bigint       not null,
    sku_id           bigint       not null,
    barcode_snapshot varchar(64)  not null,
    product_snapshot json         not null,
    quantity         int          not null,
    seq_len          int          not null,
    seq_start        bigint       not null,
    seq_end          bigint       not null,
    create_time      datetime     null,
    key idx_qbi_batch (batch_id),
    key idx_qbi_sku (tenant_id, sku_id)
) engine = innodb comment = '批次SKU发码明细与商品快照';

create table qrcode_print_template (
    id             bigint       auto_increment primary key,
    tenant_id      varchar(20)  not null,
    name           varchar(100) not null,
    width_mm       decimal(6,2) not null default 40.00,
    height_mm      decimal(6,2) not null default 30.00,
    margin_mm      decimal(5,2) not null default 2.00,
    qr_size_mm     decimal(6,2) not null default 18.00,
    layout         varchar(20)  not null default 'qr_left',
    font_size_pt   decimal(4,1) not null default 7.0,
    show_fields    varchar(500) not null,
    footer_text    varchar(200) null,
    is_default     char(1)      not null default '0',
    create_by      bigint       null,
    create_time    datetime     null,
    update_by      bigint       null,
    update_time    datetime     null,
    key idx_qpt_tenant (tenant_id)
) engine = innodb comment = '企业单列溯源标签模板';

insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                      visible, status, perms, icon, create_by, create_time, remark)
values (901301, '溯源码生成', 9013, 1, '', null, 1, 0, 'F', '0', '0', 'fawrs:qrcode:edit', '#', 1, now(),
        '按 SKU 生成全局唯一溯源码');

update sys_tenant_package
set menu_ids = concat(menu_ids, ',901301')
where package_id = 900001
  and find_in_set(9013, menu_ids) > 0
  and find_in_set(901301, menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 901301
from sys_role r
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key in ('admin', 'ops')
  and not exists (select 1 from sys_role_menu rm where rm.role_id = r.role_id and rm.menu_id = 901301);

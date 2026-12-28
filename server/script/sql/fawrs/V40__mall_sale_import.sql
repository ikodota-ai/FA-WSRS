-- Phase E: 商城销售手工/Excel 补报（MySQL 5.7）

alter table sale_order
    add column external_order_no varchar(80) null comment '外部商城订单号' after request_id,
    add column external_mch_id varchar(32) null comment '外部商城主体/商户ID' after external_order_no,
    add column external_payload_hash char(64) null comment '外部订单规范化内容SHA-256' after external_mch_id,
    add column import_batch_id bigint null comment '商城补报批次ID' after external_payload_hash,
    add column report_channel varchar(16) null comment '上报方式(MANUAL/API)' after source,
    add column external_sale_time datetime null comment '外部商城销售时间' after biz_date,
    add unique key uk_order_external (tenant_id, external_mch_id, external_order_no),
    add key idx_order_import_batch (import_batch_id),
    add key idx_order_external_sale_time (external_sale_time);

create table sale_import_batch (
    id               bigint auto_increment primary key,
    tenant_id        varchar(20) not null comment '租户编号',
    batch_no         varchar(40) not null comment '导入批次号',
    file_name        varchar(255) null comment '原始文件名',
    status           varchar(16) not null default 'PROCESSING' comment 'PROCESSING/SUCCESS/FAILED',
    total_rows       int not null default 0 comment '数据行数',
    order_count      int not null default 0 comment '本次新增订单数',
    duplicate_count  int not null default 0 comment '幂等跳过订单数',
    error_count      int not null default 0 comment '错误行数',
    error_message    varchar(2000) null comment '批次级失败原因',
    operator_id      bigint null comment '操作人系统用户ID',
    operator_name    varchar(64) null comment '操作人姓名快照',
    create_time      datetime null,
    update_time      datetime null,
    unique key uk_sib_batch_no (tenant_id, batch_no),
    key idx_sib_tenant_time (tenant_id, create_time)
) engine=innodb default charset=utf8mb4 comment '商城销售补报批次';

create table sale_import_error (
    id                bigint auto_increment primary key,
    tenant_id         varchar(20) not null,
    batch_id          bigint not null,
    row_no            int null comment 'Excel 行号（含表头）',
    external_order_no varchar(80) null,
    unique_value     varchar(512) null comment '原始溯源码或URL，截断保存',
    error_message     varchar(1000) not null,
    create_time       datetime null,
    key idx_sie_batch (tenant_id, batch_id, row_no)
) engine=innodb default charset=utf8mb4 comment '商城销售补报错误行';

alter table sys_tenant
    add column mall_mch_id varchar(32) null comment '平台绑定的商城主体/商户ID（平台维护）' after domain;

alter table salesperson
    add column mall_distribution_id varchar(64) null comment '第三方商城分销员ID' after wecom_userid,
    add unique key uk_sp_mall_distribution (tenant_id, mall_distribution_id);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 900501, '商城补报', 9005, 1, '', null, 1, 0, 'F', '0', '0',
       'fawrs:mallSale:import', '#', 1, now(), 'Excel 补报第三方商城销售'
from dual where not exists (select 1 from sys_menu where menu_id = 900501);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',900501')
where package_id = 900001 and find_in_set('900501', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 900501
from sys_role r
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = 900501
  );

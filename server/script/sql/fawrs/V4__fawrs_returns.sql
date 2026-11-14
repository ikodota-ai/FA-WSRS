-- ----------------------------
-- FA-WSRS V4：退货单（M2 退货/作废）+ 销售单已退件数 + 退货管理菜单
-- ----------------------------

-- 销售单冗余已退总件数（大屏/报表回落聚合用）
alter table sale_order add column returned_qty int not null default 0 comment '已退总件数' after total_amount;

-- 退货单
create table sale_return_order (
    id              bigint        auto_increment comment '主键',
    tenant_id       varchar(20)   not null       comment '租户id',
    order_id        bigint        not null       comment '原销售单id',
    return_no       varchar(32)   not null       comment '退货单号',
    request_id      varchar(64)   not null       comment '幂等键(客户端生成)',
    type            varchar(10)   not null       comment '类型(partial部分退/void整单作废)',
    total_qty       int           not null default 0 comment '退货总件数',
    total_amount    decimal(12,2) not null default 0.00 comment '退货总金额',
    reason          varchar(255)  default null   comment '退货原因',
    erp_sync_status varchar(10)   default 'none' comment 'ERP同步(none/pending/success/error)',
    create_time     datetime                               comment '创建时间',
    primary key (id),
    unique key uk_return_tenant_request (tenant_id, request_id),
    unique key uk_return_no (return_no),
    key idx_return_order (tenant_id, order_id),
    key idx_return_tenant_date (tenant_id, create_time)
) engine = innodb comment = '退货单';

-- 退货明细（快照）
create table sale_return_item (
    id            bigint        auto_increment comment '主键',
    tenant_id     varchar(20)   not null       comment '租户id',
    return_id     bigint        not null       comment '退货单id',
    order_item_id bigint        not null       comment '原销售明细id',
    sku_id        bigint        not null       comment 'SKU id(快照)',
    barcode       varchar(64)   not null       comment '条码快照',
    product_code  varchar(64)   not null       comment '货号快照',
    product_name  varchar(128)  not null       comment '款名快照',
    color_name    varchar(64)   not null       comment '颜色快照',
    size_name     varchar(64)   not null       comment '尺码快照',
    qty           int           not null       comment '退货数量',
    amount        decimal(12,2) not null       comment '退货金额(qty*unit_price)',
    primary key (id),
    key idx_ritem_return (tenant_id, return_id)
) engine = innodb comment = '退货明细';

-- 菜单：退货管理（挂批发业务目录）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9006, '退货管理', 9000, 6, 'return', 'fawrs/return/index', 1, 0, 'C', '0', '0', 'fawrs:return:list', 'refresh_left', 1, now(), '');

-- 套餐与租户管理员角色补授权
update sys_tenant_package set menu_ids = concat(menu_ids, ',9006') where package_id = 900001 and menu_ids not like '%9006%';
insert into sys_role_menu (role_id, menu_id) values (900001, 9006), (900002, 9006);

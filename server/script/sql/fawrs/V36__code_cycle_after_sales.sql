-- V36 溯源码多销售周期、逐码退货、售后审计。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/qrcode-v36-preflight.sql。
-- 不重置现有码状态，不补造风险或佣金数据。

create table qrcode_code_cycle (
    id                    bigint auto_increment primary key,
    tenant_id             varchar(20) not null comment '租户id',
    code_id               bigint not null comment '溯源码id',
    cycle_no              int not null comment '同一码内从1递增的销售轮次',
    order_id              bigint not null comment '销售单id',
    order_item_id         bigint not null comment '销售明细id',
    order_qrcode_id       bigint not null comment '销售单-码关联id',
    status                varchar(16) not null default 'REPORTED' comment 'REPORTED/CLAIMED/RETURNED',
    reward_outcome        varchar(16) null comment 'NONE/FAILED/SUCCESS',
    report_salesperson_id bigint null comment '唯一上报/归属店员id',
    report_merchant_id    bigint null comment '上报时商家快照',
    report_store_id       bigint null comment '上报时门店快照',
    report_operator_type  varchar(20) null comment '提交人类型',
    report_operator_id    bigint null comment '提交人id',
    report_operator_name  varchar(64) null comment '提交人名称',
    report_time           datetime null comment '上报时间',
    return_id             bigint null comment '退货单id',
    return_order_no       varchar(64) null comment '退货单号',
    return_time           datetime null comment '退货时间',
    baseline_flag         char(1) not null default '0' comment '是否历史基线周期',
    create_time           datetime null,
    update_time           datetime null,
    unique key uk_qcc_code_cycle (code_id, cycle_no),
    unique key uk_qcc_order_qrcode (order_qrcode_id),
    key idx_qcc_order (tenant_id, order_id),
    key idx_qcc_staff_time (tenant_id, report_salesperson_id, report_time),
    key idx_qcc_return (return_id)
) engine=innodb default charset=utf8mb4 comment='溯源码销售周期';

create table sale_return_code (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    return_id      bigint not null comment '退货单id',
    return_item_id bigint not null comment '退货明细id',
    order_id       bigint not null comment '原销售单id',
    order_item_id  bigint not null comment '原销售明细id',
    code_id        bigint not null comment '溯源码id',
    cycle_id       bigint not null comment '被退回的销售周期id',
    unique_value   varchar(64) not null comment '码值冗余',
    create_time    datetime null,
    unique key uk_src_cycle (cycle_id),
    key idx_src_return (tenant_id, return_id),
    key idx_src_code (code_id)
) engine=innodb default charset=utf8mb4 comment='退货单-具体溯源码';

create table qrcode_code_operation_log (
    id            bigint auto_increment primary key,
    tenant_id     varchar(20) not null,
    code_id       bigint not null,
    cycle_id      bigint null,
    action        varchar(32) not null comment 'MANUAL_REACTIVATE等',
    reason        varchar(500) not null,
    operator_id   bigint null,
    operator_name varchar(64) null,
    create_time   datetime null,
    key idx_qcol_code (tenant_id, code_id, create_time)
) engine=innodb default charset=utf8mb4 comment='溯源码人工操作审计';

alter table qrcode_unique_code
    add column current_cycle_id bigint null comment '最新销售周期id' after status,
    add key idx_quc_current_cycle (current_cycle_id);

alter table qrcode_payment_order
    add column cycle_id bigint null comment '销售周期id' after code_id,
    add key idx_qpo_cycle (cycle_id);

alter table qrcode_claim_log
    add column cycle_id bigint null comment '销售周期id' after code_id,
    add key idx_qcl_cycle (cycle_id);

alter table qrcode_add_intent
    add column cycle_id bigint null comment '销售周期id' after code_id,
    add key idx_qai_cycle (cycle_id);

alter table qrcode_scan_log
    add column cycle_id bigint null comment '扫码时最新销售周期id' after code_id,
    add key idx_qsl_cycle (cycle_id);

-- 每枚有销售关联的历史码只取最新关联建立一个基线周期；更早关联仍保留在原销售单中。
insert into qrcode_code_cycle (
    tenant_id, code_id, cycle_no, order_id, order_item_id, order_qrcode_id,
    status, reward_outcome, report_salesperson_id, report_merchant_id, report_store_id,
    report_operator_type, report_operator_id, report_operator_name, report_time,
    return_order_no, return_time, baseline_flag, create_time, update_time
)
select
    c.tenant_id, c.id, 1, l.order_id, l.item_id, l.id,
    case
        when c.status = '2' and c.return_flag = '1' then 'RETURNED'
        when c.status = '2' then 'CLAIMED'
        when c.status = '1' then 'REPORTED'
        else 'RETURNED'
    end,
    case
        when c.status = '2' then 'SUCCESS'
        when c.status = '0' then 'NONE'
        else null
    end,
    c.claim_salesperson_id,
    coalesce(c.report_merchant_id, so.merchant_id),
    coalesce(c.report_store_id, so.store_id),
    c.report_operator_type, c.report_operator_id, c.report_operator_name,
    coalesce(c.report_time, l.create_time),
    case when c.return_flag = '1' then c.return_order_no else null end,
    case when c.return_flag = '1' then c.return_time else null end,
    '1', coalesce(l.create_time, now()), now()
from qrcode_unique_code c
join (
    select code_id, max(id) as latest_link_id
    from sale_order_qrcode
    group by code_id
) latest on latest.code_id = c.id
join sale_order_qrcode l on l.id = latest.latest_link_id
join sale_order so on so.id = l.order_id;

update qrcode_unique_code c
join qrcode_code_cycle cc on cc.code_id = c.id and cc.cycle_no = 1
set c.current_cycle_id = cc.id
where c.current_cycle_id is null;

update qrcode_payment_order p
join qrcode_unique_code c on c.id = p.code_id
set p.cycle_id = c.current_cycle_id
where p.cycle_id is null and c.current_cycle_id is not null;

update qrcode_claim_log cl
join qrcode_unique_code c on c.id = cl.code_id
set cl.cycle_id = c.current_cycle_id
where cl.cycle_id is null and c.current_cycle_id is not null;

update qrcode_add_intent ai
join qrcode_unique_code c on c.id = ai.code_id
set ai.cycle_id = c.current_cycle_id
where ai.cycle_id is null and c.current_cycle_id is not null;

update qrcode_scan_log sl
join qrcode_unique_code c on c.id = sl.code_id
set sl.cycle_id = c.current_cycle_id
where sl.cycle_id is null and c.current_cycle_id is not null;

-- 原“退货管理”升级为“售后中心”，菜单 id 不变，现有角色关系继续有效。
update sys_menu
set menu_name = '售后中心',
    path = 'aftersale',
    component = 'fawrs/aftersale/index',
    perms = 'fawrs:afterSale:list',
    remark = '退货、具体溯源码、奖励与佣金冲正（佣金在后续阶段开放）'
where menu_id = 9006;

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 900601, '售后导出', 9006, 1, '', null, 1, 0, 'F', '0', '0',
       'fawrs:afterSale:export', '#', 1, now(), '导出退货码级售后明细'
from dual
where not exists (select 1 from sys_menu where menu_id = 900601);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 900602, '售后处理', 9006, 2, '', null, 1, 0, 'F', '0', '0',
       'fawrs:afterSale:handle', '#', 1, now(), '历史异常码重新激活等处理'
from dual
where not exists (select 1 from sys_menu where menu_id = 900602);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',9006')
where package_id = 900001
  and find_in_set('9006', menu_ids) = 0;

update sys_tenant_package
set menu_ids = concat(menu_ids, ',900601,900602')
where package_id = 900001
  and find_in_set('900601', menu_ids) = 0;

update sys_tenant_package
set menu_ids = concat(menu_ids, ',900602')
where package_id = 900001
  and find_in_set('900602', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 900601
from sys_role r
join sys_role_menu rm on rm.role_id = r.role_id and rm.menu_id = 9006
where r.del_flag = '0'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = 900601
  );

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 900602
from sys_role r
join sys_role_menu rm on rm.role_id = r.role_id and rm.menu_id = 9006
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = 900602
  );

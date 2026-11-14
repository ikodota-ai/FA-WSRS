-- ----------------------------
-- FA-WSRS 业务表 V8：ERP 网关（租户配置/同步日志）+ 厂家域（登录关联/名下批发商）+ 厂家代付
-- 博翔零售快速报销售系统 · 博翔软件
-- ----------------------------

-- 租户级 ERP 对接配置（批发商后台·ERP 对接页维护；app_secret AES 加密存储）
create table tenant_erp_config (
    id             bigint       auto_increment comment '主键',
    tenant_id      varchar(20)  not null       comment '租户id',
    erp_type       varchar(20)  not null default 'http' comment '适配器类型(demo进程内演示/http通用HTTP JSON)',
    base_url       varchar(255) default ''     comment 'ERP 服务地址(http类型)',
    app_key        varchar(64)  default ''     comment 'AppKey',
    app_secret_enc varchar(512) default ''     comment 'AppSecret(AES加密)',
    status         char(1)      default '1'    comment '启用状态(0启用 1停用)',
    last_test_time datetime     default null   comment '最近测试时间',
    remark         varchar(500) default null   comment '备注',
    create_time    datetime                              comment '创建时间',
    update_time    datetime                              comment '更新时间',
    primary key (id),
    unique key uk_erp_config_tenant (tenant_id)
) engine = innodb comment = '租户ERP对接配置';

-- ERP 同步日志（推送留痕/手动重推/定时补偿）
create table erp_sync_log (
    id               bigint       auto_increment comment '主键',
    tenant_id        varchar(20)  not null       comment '租户id',
    doc_type         varchar(10)  not null       comment '单据类型(sale销售单/return退货单)',
    doc_id           bigint       not null       comment '单据id',
    doc_no           varchar(40)  not null       comment '单据编号',
    status           varchar(10)  not null default 'pending' comment '状态(pending待推送/success成功/error失败)',
    retry_count      int          default 0      comment '已重试次数',
    erp_doc_no       varchar(64)  default null   comment 'ERP 回写单号',
    request_payload  text                        comment '请求报文',
    response_payload text                        comment '响应报文',
    error_msg        varchar(2000) default null  comment '失败原因',
    create_time      datetime                              comment '创建时间',
    update_time      datetime                              comment '更新时间',
    primary key (id),
    key idx_sync_tenant_status (tenant_id, status),
    key idx_sync_doc (doc_type, doc_id),
    key idx_sync_create (create_time)
) engine = innodb comment = 'ERP同步日志';

-- 厂家登录租户（厂家管理员经此租户登录 admin SPA）
alter table factory add column login_tenant_id varchar(20) default null comment '厂家登录租户id' after status;

-- 厂家-批发商关联（一个批发商至多属于一个厂家；平台级表，已加 tenant.excludes）
create table factory_tenant (
    id          bigint      auto_increment comment '主键',
    factory_id  bigint      not null       comment '厂家id',
    tenant_id   varchar(20) not null       comment '批发商租户id',
    create_time datetime                             comment '创建时间',
    primary key (id),
    unique key uk_factory_tenant (tenant_id),
    key idx_factory (factory_id)
) engine = innodb comment = '厂家-批发商关联';

-- 厂家代付：支付单记录代付厂家（payer_type=factory 时非空）
alter table pay_order add column payer_factory_id bigint default null comment '代付厂家id' after payer_type;

-- 菜单：批发商-ERP对接（挂批发业务目录）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9010, 'ERP对接', 9000, 10, 'erp', 'fawrs/erp/index', 1, 0, 'C', '0', '0', 'fawrs:erp:config', 'guide', 1, now(), '配置→测试→启用 三步引导');
update sys_tenant_package set menu_ids = concat(menu_ids, ',9010') where package_id = 900001 and menu_ids not like '%9010%';
insert into sys_role_menu (role_id, menu_id) values (900001, 9010), (900002, 9010);

-- 菜单：平台-厂家管理（挂平台运营目录）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9107, '厂家管理', 9100, 7, 'factory', 'fawrs/platform/factory', 1, 0, 'C', '0', '0', 'fawrs:platform:factory', 'star', 1, now(), '厂家开户/关联批发商');

-- 菜单：厂家中心目录（厂家登录租户可见；厂家套餐 900003）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9200, '厂家中心', 0, 80, 'factory', null, 1, 0, 'M', '0', '0', '', 'star', 1, now(), 'FA-WSRS 厂家域'),
       (9201, '全国看板', 9200, 1, 'dashboard', 'fawrs/factory/dashboard', 1, 0, 'C', '0', '0', 'fawrs:factory:dashboard', 'chart', 1, now(), '分省/分批发商/趋势'),
       (9202, '关联批发商', 9200, 2, 'tenants', 'fawrs/factory/tenants', 1, 0, 'C', '0', '0', 'fawrs:factory:tenants', 'peoples', 1, now(), ''),
       (9203, '代充值', 9200, 3, 'recharge', 'fawrs/factory/recharge', 1, 0, 'C', '0', '0', 'fawrs:factory:recharge', 'money', 1, now(), '厂家代付'),
       (9204, '厂家大屏', 9200, 4, 'screen', 'fawrs/factory/screen/index', 1, 0, 'C', '0', '0', 'fawrs:factory:screen', 'monitor', 1, now(), '全屏静态路由 /fawrs/factory/screen');

insert into sys_tenant_package (package_id, package_name, menu_ids, remark, menu_check_strictly, status, del_flag, create_by, create_time)
values (900003, '厂家套餐', '1,100,101,9200,9201,9202,9203,9204', 'FA-WSRS 厂家登录租户套餐', 1, '0', '0', 1, now());

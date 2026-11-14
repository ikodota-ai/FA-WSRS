-- ----------------------------
-- FA-WSRS 业务表 V1：组织 / 商品主数据 / 销售单据
-- 博翔零售快速报销售系统 · 博翔软件
-- 说明：tenant_id 对应 sys_tenant.tenant_id（varchar(20)）；业务表主键自增；金额 DECIMAL(12,2)
-- ----------------------------

-- 厂家/品牌方（可选上级）
create table factory (
    id           bigint       auto_increment comment '主键',
    name         varchar(128) not null       comment '厂家名称',
    contact      varchar(64)  default ''     comment '联系人',
    phone        varchar(32)  default ''     comment '联系电话',
    status       char(1)      default '0'    comment '状态（0正常 1停用）',
    remark       varchar(500) default null   comment '备注',
    create_time  datetime                              comment '创建时间',
    update_time  datetime                              comment '更新时间',
    primary key (id)
) engine = innodb comment = '厂家/品牌方';

-- 商家/客户（批发商下游，可有多个门店；商家账号可登录）
create table merchant (
    id              bigint       auto_increment comment '主键',
    tenant_id       varchar(20)  not null       comment '租户id',
    code            varchar(32)  not null       comment '商家编码',
    name            varchar(128) not null       comment '商家名称',
    contact         varchar(64)  default ''     comment '联系人',
    phone           varchar(32)  default ''     comment '联系电话',
    password        varchar(100) not null       comment '登录密码(bcrypt)',
    failed_attempts int          default 0      comment '连续失败次数',
    locked_until    datetime     default null   comment '锁定至',
    status          char(1)      default '0'    comment '状态（0正常 1停用）',
    remark          varchar(500) default null   comment '备注',
    create_time     datetime                              comment '创建时间',
    update_time     datetime                              comment '更新时间',
    primary key (id),
    unique key uk_merchant_code (code),
    key idx_merchant_tenant (tenant_id)
) engine = innodb comment = '商家/客户';

-- 门店（报销售主体；门店账号登录）
create table store (
    id              bigint       auto_increment comment '主键',
    tenant_id       varchar(20)  not null       comment '租户id',
    merchant_id     bigint       not null       comment '所属商家id',
    code            varchar(32)  not null       comment '门店编码',
    name            varchar(128) not null       comment '门店名称',
    province        varchar(32)  default ''     comment '省',
    city            varchar(32)  default ''     comment '市',
    district        varchar(32)  default ''     comment '区县',
    address         varchar(255) default ''     comment '详细地址',
    lng             decimal(10,6) default null  comment '经度',
    lat             decimal(10,6) default null  comment '纬度',
    password        varchar(100) not null       comment '登录密码(bcrypt)',
    failed_attempts int          default 0      comment '连续失败次数',
    locked_until    datetime     default null   comment '锁定至',
    status          char(1)      default '0'    comment '状态（0正常 1停用）',
    create_time     datetime                              comment '创建时间',
    update_time     datetime                              comment '更新时间',
    primary key (id),
    unique key uk_store_code (code),
    key idx_store_tenant (tenant_id),
    key idx_store_merchant (merchant_id)
) engine = innodb comment = '门店';

-- 店员/营业员（停用式软删；设置密码后可登录店员端）
create table salesperson (
    id              bigint       auto_increment comment '主键',
    tenant_id       varchar(20)  not null       comment '租户id',
    store_id        bigint       not null       comment '所属门店id',
    name            varchar(64)  not null       comment '姓名',
    password        varchar(100) default null   comment '店员密码(bcrypt，空=不可登录)',
    is_default      char(1)      default '0'    comment '是否默认店员（0否 1是）',
    failed_attempts int          default 0      comment '连续失败次数',
    locked_until    datetime     default null   comment '锁定至',
    status          char(1)      default '0'    comment '状态（0正常 1停用）',
    create_time     datetime                              comment '创建时间',
    update_time     datetime                              comment '更新时间',
    primary key (id),
    unique key uk_sp_store_name (store_id, name)
) engine = innodb comment = '店员/营业员';

-- 商品（款/货号）
create table product (
    id           bigint        auto_increment comment '主键',
    tenant_id    varchar(20)   not null       comment '租户id',
    code         varchar(64)   not null       comment '货号',
    name         varchar(128)  not null       comment '款名',
    category     varchar(64)   default ''     comment '品类',
    brand        varchar(64)   default ''     comment '品牌',
    year         varchar(16)   default ''     comment '年份',
    season       varchar(16)   default ''     comment '季节',
    gender       varchar(16)   default ''     comment '性别',
    fabric       varchar(128)  default ''     comment '面料',
    supplier     varchar(128)  default ''     comment '供应商',
    retail_price decimal(12,2) not null default 0.00 comment '吊牌价',
    source       varchar(10)   default 'manual' comment '来源(manual手工/ocr/erp)',
    status       char(1)       default '0'    comment '状态（0正常 1停用）',
    remark       varchar(500)  default null   comment '备注',
    create_time  datetime                               comment '创建时间',
    update_time  datetime                               comment '更新时间',
    primary key (id),
    unique key uk_product_tenant_code (tenant_id, code)
) engine = innodb comment = '商品(款)';

-- 色码 SKU
create table product_sku (
    id          bigint      auto_increment comment '主键',
    tenant_id   varchar(20) not null       comment '租户id',
    product_id  bigint      not null       comment '商品id',
    color_code  varchar(32) not null       comment '颜色编码',
    color_name  varchar(64) not null       comment '颜色名称',
    size_code   varchar(32) not null       comment '尺码编码',
    size_name   varchar(64) not null       comment '尺码名称',
    sku_code    varchar(64) default ''     comment 'SKU编码',
    status      char(1)     default '0'    comment '状态（0正常 1停用）',
    create_time datetime                             comment '创建时间',
    primary key (id),
    unique key uk_sku_pcs (tenant_id, product_id, color_code, size_code),
    key idx_sku_product (product_id)
) engine = innodb comment = '商品SKU(色码)';

-- SKU 条码（一 SKU N 码）
create table sku_barcode (
    id           bigint      auto_increment comment '主键',
    tenant_id    varchar(20) not null       comment '租户id',
    sku_id       bigint      not null       comment 'SKU id',
    barcode      varchar(64) not null       comment '条码',
    barcode_type varchar(10) default 'code128' comment '码制(code128/ean13)',
    is_primary   char(1)     default '0'    comment '是否主条码',
    create_time  datetime                             comment '创建时间',
    primary key (id),
    unique key uk_barcode_tenant (tenant_id, barcode),
    key idx_barcode_sku (sku_id)
) engine = innodb comment = 'SKU条码';

-- 销售单
create table sale_order (
    id              bigint        auto_increment comment '主键',
    tenant_id       varchar(20)   not null       comment '租户id',
    store_id        bigint        not null       comment '门店id',
    merchant_id     bigint        not null       comment '商家id(冗余)',
    order_no        varchar(32)   not null       comment '单号',
    request_id      varchar(64)   not null       comment '幂等键(客户端生成)',
    status          varchar(20)   not null default 'submitted' comment '状态(submitted/partial_returned/voided)',
    source          varchar(10)   not null default 'scan' comment '来源(scan/ocr)',
    total_qty       int           not null default 0 comment '总件数',
    total_amount    decimal(12,2) not null default 0.00 comment '总金额(吊牌价口径)',
    biz_date        date          not null       comment '业务日期',
    erp_sync_status varchar(10)   default 'none' comment 'ERP同步(none/pending/success/error)',
    remark          varchar(500)  default null   comment '备注',
    create_time     datetime                               comment '创建时间',
    update_time     datetime                               comment '更新时间',
    primary key (id),
    unique key uk_order_tenant_request (tenant_id, request_id),
    unique key uk_order_no (order_no),
    key idx_order_store_date (store_id, biz_date),
    key idx_order_tenant_date (tenant_id, biz_date)
) engine = innodb comment = '销售单';

-- 销售明细（快照）
create table sale_order_item (
    id           bigint        auto_increment comment '主键',
    tenant_id    varchar(20)   not null       comment '租户id',
    order_id     bigint        not null       comment '销售单id',
    sku_id       bigint        not null       comment 'SKU id',
    barcode      varchar(64)   not null       comment '条码快照',
    product_code varchar(64)   not null       comment '货号快照',
    product_name varchar(128)  not null       comment '款名快照',
    color_name   varchar(64)   not null       comment '颜色快照',
    size_name    varchar(64)   not null       comment '尺码快照',
    qty          int           not null       comment '数量',
    returned_qty int           not null default 0 comment '已退数量',
    unit_price   decimal(12,2) not null       comment '吊牌价快照',
    amount       decimal(12,2) not null       comment '金额(qty*unit_price)',
    primary key (id),
    key idx_item_order (order_id)
) engine = innodb comment = '销售明细';

-- 销售单-店员（多对多）
create table sale_order_salesperson (
    id               bigint      auto_increment comment '主键',
    tenant_id        varchar(20)  not null       comment '租户id',
    order_id         bigint      not null       comment '销售单id',
    salesperson_id   bigint      not null       comment '店员id',
    salesperson_name varchar(64)  not null      comment '店员姓名快照',
    primary key (id),
    key idx_sos_order (order_id)
) engine = innodb comment = '销售单-店员';

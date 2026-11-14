-- ----------------------------
-- FA-WSRS V10：微信第三方平台代发（M5）租户品牌/授权方/发布流水线 + 菜单
-- ----------------------------

-- 租户品牌配置（代发小程序品牌化；名称/logo/主题色）
create table tenant_brand (
    id          bigint      auto_increment comment '主键',
    tenant_id   varchar(20) not null       comment '租户id',
    brand_name  varchar(64) not null       comment '品牌名称',
    logo        varchar(255) default null  comment '品牌Logo URL',
    theme_color varchar(16)  default '#409EFF' comment '主题色',
    create_time datetime                             comment '创建时间',
    update_time datetime                             comment '更新时间',
    primary key (id),
    unique key uk_brand_tenant (tenant_id)
) engine = innodb comment = '租户品牌配置';

-- 第三方平台授权方（租户小程序；token AES 加密存储）
create table wechat_open_authorizer (
    id                bigint       auto_increment comment '主键',
    tenant_id         varchar(20)  not null       comment '租户id',
    authorizer_appid  varchar(40)  not null       comment '授权方小程序appid',
    access_token      varchar(512)  default null  comment 'authorizer_access_token(AES)',
    refresh_token     varchar(512)  default null  comment 'authorizer_refresh_token(AES)',
    func_info         varchar(500)  default null  comment '权限集(JSON)',
    status            char(1)      not null default '0' comment '状态(0已授权 1已取消)',
    auth_time         datetime                            comment '授权时间',
    create_time       datetime                            comment '创建时间',
    update_time       datetime                            comment '更新时间',
    primary key (id),
    unique key uk_authorizer_tenant (tenant_id)
) engine = innodb comment = '微信第三方平台授权方';

-- 小程序代发布流水线（模板库→草稿→审核→发布状态跟踪）
create table wechat_open_release (
    id           bigint       auto_increment comment '主键',
    tenant_id    varchar(20)  not null       comment '租户id',
    template_id  varchar(40)   default null  comment '模板库模板ID',
    draft_id     varchar(40)   default null  comment '草稿ID',
    version      varchar(20)   default null  comment '版本号(如 1.0.0)',
    status       varchar(20)  not null default 'draft' comment '状态(draft草稿/auditing审核中/rejected已驳回/released已发布)',
    ext_json     text                          comment '渲染后的 ext.json',
    audit_id     varchar(40)   default null  comment '审核单ID',
    reject_reason varchar(255) default null  comment '驳回原因',
    release_time datetime                            comment '发布时间',
    create_time  datetime                            comment '创建时间',
    update_time  datetime                            comment '更新时间',
    primary key (id),
    key idx_release_tenant (tenant_id, id)
) engine = innodb comment = '小程序代发布流水线';

-- 菜单：9110 平台-小程序代发
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9110, '小程序代发', 9100, 10, 'wechatopen', 'fawrs/platform/wechatopen', 1, 0, 'C', '0', '0', 'fawrs:platform:wechatopen', 'platform', 1, now(), '品牌配置/授权托管/代发布流水线');

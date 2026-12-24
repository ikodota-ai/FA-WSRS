-- V34 新版微信商家转账、免确认授权与回调事件幂等。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/qrcode-v34-preflight.sql。

alter table tenant_wework_config
    modify column provider varchar(20) not null default 'mock' comment 'mock/wework/wx_transfer',
    add column transfer_mode varchar(20) null comment '新版转账模式 confirm/auto' after provider,
    add column transfer_appid varchar(64) null comment '收款openid所属AppID' after mch_id,
    add column transfer_scene_id varchar(64) null comment '微信转账场景ID' after transfer_appid,
    add column transfer_scene_report text null comment '转账场景报备信息JSON' after transfer_scene_id,
    add column merchant_private_key_enc text null comment '商户API私钥（AES加密）' after api_v3_key_enc,
    add column merchant_cert_serial varchar(128) null comment '商户证书序列号' after merchant_private_key_enc,
    add column wechatpay_public_key_id varchar(128) null comment '微信支付公钥ID' after merchant_cert_serial,
    add column wechatpay_public_key_enc text null comment '微信支付公钥（AES加密）' after wechatpay_public_key_id,
    add column transfer_single_max_fen int not null default 20000 comment '本商户单笔转账上限（分）' after wechatpay_public_key_enc;

alter table qrcode_payment_order
    add column mch_id varchar(32) null comment '支付单固化商户号' after channel,
    add column appid varchar(64) null comment '支付单固化收款AppID' after mch_id,
    add column transfer_mode varchar(20) null comment '支付单固化转账模式' after appid,
    add column channel_status varchar(40) null comment '微信渠道原始状态' after transfer_mode,
    add column package_info varchar(1024) null comment '用户确认收款package，仅对当前顾客返回' after channel_status,
    add column customer_id bigint null comment '领取顾客身份id' after package_info,
    add column authorization_id varchar(128) null comment '免确认授权id' after customer_id,
    add key idx_qpo_channel_query (tenant_id, channel_status, next_query_time);

create table qrcode_transfer_auth (
    id                   bigint auto_increment primary key,
    tenant_id            varchar(20)  not null comment '租户id',
    customer_id          bigint       null comment '顾客身份id',
    external_userid_hash char(64)     not null comment 'external_userid SHA-256',
    mch_id               varchar(32)  not null comment '商户号',
    appid                varchar(64)  not null comment '收款AppID',
    scene_id             varchar(64)  null comment '转账场景ID',
    out_authorization_no varchar(64)  not null comment '商户授权单号',
    authorization_id     varchar(128) null comment '微信授权id',
    channel_status       varchar(40)  not null comment '渠道授权状态',
    request_time         datetime     null,
    success_time         datetime     null,
    expire_time          datetime     null,
    create_time          datetime     null,
    update_time          datetime     null,
    unique key uk_qwta_out_no (out_authorization_no),
    key idx_qwta_lookup (tenant_id, mch_id, appid, external_userid_hash, scene_id, channel_status)
) engine=innodb default charset=utf8mb4 comment='新版商家转账免确认授权';

create table qrcode_payment_event (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20)  not null comment '租户id',
    event_id       varchar(128) not null comment '微信回调事件id',
    event_type     varchar(64)  null,
    mch_bill_no    varchar(64)  null comment '商户转账单号',
    channel_status varchar(40)  null,
    process_status varchar(20)  not null default 'RECEIVED' comment 'RECEIVED/PROCESSED',
    create_time    datetime     null,
    update_time    datetime     null,
    unique key uk_qwpe_tenant_event (tenant_id, event_id),
    key idx_qwpe_bill (mch_bill_no)
) engine=innodb default charset=utf8mb4 comment='微信支付回调事件幂等记录';

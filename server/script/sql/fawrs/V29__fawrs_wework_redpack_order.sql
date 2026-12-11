create table qrcode_add_intent (
    id               bigint auto_increment primary key,
    tenant_id        varchar(20)  not null,
    code_id          bigint       not null,
    unique_value     varchar(64)  not null,
    state_hash       char(64)     not null comment '随机state的SHA-256',
    status           varchar(16)  not null default 'CREATED' comment 'CREATED/ADDED/EXPIRED',
    config_id        varchar(64)  null,
    qr_url           varchar(500) null,
    external_userid  varchar(64)  null,
    expire_time      datetime     not null,
    added_time       datetime     null,
    create_time      datetime     null,
    unique key uk_qai_state_hash (state_hash),
    key idx_qai_code (tenant_id, code_id, status)
) engine = innodb comment = '按溯源码创建的临时加微意图';

create table qrcode_payment_order (
    id                 bigint auto_increment primary key,
    tenant_id          varchar(20)  not null,
    code_id            bigint       not null,
    unique_value       varchar(64)  not null,
    activity_id        bigint       not null,
    bind_id            bigint       not null,
    user_hash          char(64)     not null comment 'external_userid稳定哈希',
    mch_billno         varchar(32)  null comment '本地事务内按发放单ID回填',
    amount_fen         int          not null,
    channel            varchar(20)  not null default 'wework_redpack',
    status             varchar(16)  not null comment 'PROCESSING/UNKNOWN/SUCCESS/FAILED',
    channel_order_no   varchar(128) null,
    fail_code          varchar(64)  null,
    fail_reason        varchar(500) null,
    query_count        int          not null default 0,
    last_query_time    datetime     null,
    next_query_time    datetime     null,
    request_time       datetime     null,
    success_time       datetime     null,
    create_time        datetime     null,
    update_time        datetime     null,
    unique key uk_qpo_mch_billno (mch_billno),
    key idx_qpo_tenant_activity (tenant_id, activity_id, status),
    key idx_qpo_code (code_id),
    key idx_qpo_user_activity (tenant_id, activity_id, user_hash, status),
    key idx_qpo_next_query (status, next_query_time)
) engine = innodb comment = '企微红包发放单（原商户单号幂等查询）';

alter table qrcode_unique_code
    add column claim_inflight_no varchar(32) null comment '发放锁：当前商户单号' after claim_time,
    add column claim_bind_id     bigint      null comment '本次领奖绑定id' after claim_inflight_no,
    add key idx_quc_claim_inflight (claim_inflight_no);

alter table qrcode_wework_bind
    add column intent_id            bigint       null after id,
    add column external_userid_hash char(64)     null after external_userid,
    add column openid_enc           varchar(500) null comment '转换后的微信openid（AES）' after external_userid_hash,
    add column openid_error         varchar(200) null after openid_enc,
    add unique key uk_qwb_intent (intent_id),
    add key idx_qwb_user_hash (tenant_id, external_userid_hash);

update qrcode_wework_bind
set external_userid_hash = sha2(external_userid, 256)
where external_userid_hash is null;

alter table tenant_wework_config
    add column contact_userids       varchar(500) null comment '临时联系我接待成员userid，逗号分隔' after contact_qr_url,
    add column pay_agent_id          varchar(64)  null comment '企微支付应用agentid' after agent_id,
    add column pay_secret_enc        varchar(500) null comment '企微支付应用secret（AES）' after pay_agent_id,
    add column api_v2_key_enc        varchar(500) null comment '微信支付APIv2密钥（AES）' after api_v3_key_enc,
    add column pay_cert_enc          mediumblob   null comment '商户PKCS12证书（AES加密）' after api_v2_key_enc,
    add column pay_cert_password_enc varchar(500) null comment '商户证书密码（AES）' after pay_cert_enc;

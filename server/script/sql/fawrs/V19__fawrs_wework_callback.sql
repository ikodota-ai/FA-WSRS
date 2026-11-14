-- V19 真实企微链路（M11.8，PRD §18.7/§18.9，WECHAT-COM-MAPPING.md §1/§3）
-- tenant_wework_config 补三列：自建应用 agent_id（OAuth/消息发送）、回调 Token、回调 EncodingAESKey（AES 加密）。
-- 消息链路就绪判定 msgReady = corpid + secret + agent_id + callback_token + callback_aes_key 五要素；
-- 红包就绪判定（既有 ready）= corpid + secret + mch_id + api_v3_key 四要素。
-- 新装按 V1→V19 顺序执行即可，存量库执行本文件完成迁移。

alter table tenant_wework_config add column agent_id varchar(32) null comment '企微自建应用 agentid（OAuth 换 external_userid/消息发送）' after corp_secret_enc;
alter table tenant_wework_config add column callback_token varchar(64) null comment '企微回调 Token（「联系我」回调配置）' after contact_qr_url;
alter table tenant_wework_config add column callback_aes_key_enc varchar(500) null comment '企微回调 EncodingAESKey（43 位，AES 加密存储）' after callback_token;

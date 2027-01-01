-- FA-WSRS OEM 空库初始化种子（由 deploy/gen-oem-seed.sh 生成于 2026-12-31 20:22:38，请勿手改）
-- 组成: ry_vue_5.X.sql + fawrs/V1-V48.sql + oem_clean.sql；不含任何演示数据
-- 用法: mysql --default-character-set=utf8mb4 -u<user> -p <新建空库名> < 本文件
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `billing_flow` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `request_id` varchar(64) NOT NULL COMMENT '幂等键(业务侧唯一)',
  `biz_type` varchar(20) NOT NULL COMMENT '业务类型(sale销售扣费/return退货退回/recharge_online在线充值/recharge_manual手动充值/recharge_factory厂家代充)',
  `biz_no` varchar(40) DEFAULT NULL COMMENT '关联单号',
  `change_qty` int(11) NOT NULL COMMENT '变动件数(扣为负/增为正)',
  `balance_after` int(11) NOT NULL COMMENT '变动后余额快照',
  `operator` varchar(64) DEFAULT NULL COMMENT '操作人(手动充值审计)',
  `remark` varchar(255) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_flow_tenant_request` (`tenant_id`,`request_id`),
  KEY `idx_flow_tenant_date` (`tenant_id`,`create_time`),
  KEY `idx_flow_biz` (`tenant_id`,`biz_type`,`biz_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='计费流水';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `erp_sync_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `doc_type` varchar(10) NOT NULL COMMENT '单据类型(sale销售单/return退货单)',
  `doc_id` bigint(20) NOT NULL COMMENT '单据id',
  `doc_no` varchar(40) NOT NULL COMMENT '单据编号',
  `status` varchar(10) NOT NULL DEFAULT 'pending' COMMENT '状态(pending待推送/success成功/error失败)',
  `retry_count` int(11) DEFAULT '0' COMMENT '已重试次数',
  `erp_doc_no` varchar(64) DEFAULT NULL COMMENT 'ERP 回写单号',
  `request_payload` text COMMENT '请求报文',
  `response_payload` text COMMENT '响应报文',
  `error_msg` varchar(2000) DEFAULT NULL COMMENT '失败原因',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_sync_tenant_status` (`tenant_id`,`status`),
  KEY `idx_sync_doc` (`doc_type`,`doc_id`),
  KEY `idx_sync_create` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ERP同步日志';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `fawrs_platform_config` (
  `config_key` varchar(64) NOT NULL COMMENT '配置键',
  `config_value` varchar(512) DEFAULT NULL COMMENT '配置值',
  `remark` varchar(255) DEFAULT NULL COMMENT '说明',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='FA-WSRS 平台配置';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `fawrs_platform_config` VALUES ('billing.default.alert_threshold','100','默认余额提醒阈值(件)','2026-12-31 20:22:30'),('billing.default.block_on_overdraft','0','默认欠费拦截开关(0只提醒不中断)','2026-12-31 20:22:30'),('billing.default.overdraft_limit','0','默认欠费额度(件)','2026-12-31 20:22:30'),('billing.default.price_per_item','0.05','计费默认单价(元/件)','2026-12-31 20:22:30'),('billing.notify.template.sms','SMS_LOW_BALANCE','余额不足短信模板编码','2026-12-31 20:22:30'),('billing.threshold.max','500','阈值租户自调上限(件)','2026-12-31 20:22:30'),('billing.threshold.min','50','阈值租户自调下限(件)','2026-12-31 20:22:30'),('notify.mp.tplid.arrears','','欠费提醒公众号模板ID','2026-12-31 20:22:30'),('notify.mp.tplid.low_balance','','余额不足公众号模板ID(留空用文案拼装)','2026-12-31 20:22:30'),('notify.mp.tplid.recharge_success','','充值成功公众号模板ID','2026-12-31 20:22:30'),('notify.sms.tplcode.arrears','SMS_ARREARS','欠费提醒短信模板编码(阿里云)','2026-12-31 20:22:30'),('notify.sms.tplcode.low_balance','SMS_LOW_BALANCE','余额不足短信模板编码(阿里云)','2026-12-31 20:22:30'),('notify.sms.tplcode.recharge_success','SMS_RECHARGE_SUCCESS','充值成功短信模板编码(阿里云)','2026-12-31 20:22:30'),('notify.sms.tplcode.risk_alert','SMS_RISK_ALERT','售后风险预警短信模板编码','2026-12-31 20:22:35'),('notify.tpl.arrears','欠费提醒：当前余额 {balance} 件，已欠费，请尽快充值以免影响门店报单。','欠费提醒通知文案','2026-12-31 20:22:30'),('notify.tpl.low_balance','余额不足提醒：当前余额 {balance} 件，已低于提醒阈值 {threshold} 件，请及时充值。','余额不足通知文案','2026-12-31 20:22:30'),('notify.tpl.recharge_success','充值成功：{packageName} 到账 {qty} 件，当前余额 {balance} 件。','充值成功通知文案','2026-12-31 20:22:30'),('notify.tpl.risk_alert','售后风险预警：{typeName} {targetName} 已触发 {count} 次异常退货，请及时处理。','售后风险预警通知文案','2026-12-31 20:22:35'),('qrcode.claim.min_amount_fen','100','单码红包最低金额（分）','2026-12-31 20:22:34'),('qrcode.claim.ticket_hours','24','企微/OAuth顾客会话有效小时数','2026-12-31 20:22:34');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `gen_table` (
  `table_id` bigint(20) NOT NULL COMMENT '编号',
  `data_name` varchar(200) DEFAULT '' COMMENT '数据源名称',
  `table_name` varchar(200) DEFAULT '' COMMENT '表名称',
  `table_comment` varchar(500) DEFAULT '' COMMENT '表描述',
  `sub_table_name` varchar(64) DEFAULT NULL COMMENT '关联子表的表名',
  `sub_table_fk_name` varchar(64) DEFAULT NULL COMMENT '子表关联的外键名',
  `class_name` varchar(100) DEFAULT '' COMMENT '实体类名称',
  `tpl_category` varchar(200) DEFAULT 'crud' COMMENT '使用的模板（crud单表操作 tree树表操作）',
  `package_name` varchar(100) DEFAULT NULL COMMENT '生成包路径',
  `module_name` varchar(30) DEFAULT NULL COMMENT '生成模块名',
  `business_name` varchar(30) DEFAULT NULL COMMENT '生成业务名',
  `function_name` varchar(50) DEFAULT NULL COMMENT '生成功能名',
  `function_author` varchar(50) DEFAULT NULL COMMENT '生成功能作者',
  `gen_type` char(1) DEFAULT '0' COMMENT '生成代码方式（0zip压缩包 1自定义路径）',
  `gen_path` varchar(200) DEFAULT '/' COMMENT '生成路径（不填默认项目路径）',
  `options` varchar(1000) DEFAULT NULL COMMENT '其它生成选项',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`table_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='代码生成业务表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `gen_table_column` (
  `column_id` bigint(20) NOT NULL COMMENT '编号',
  `table_id` bigint(20) DEFAULT NULL COMMENT '归属表编号',
  `column_name` varchar(200) DEFAULT NULL COMMENT '列名称',
  `column_comment` varchar(500) DEFAULT NULL COMMENT '列描述',
  `column_type` varchar(100) DEFAULT NULL COMMENT '列类型',
  `java_type` varchar(500) DEFAULT NULL COMMENT 'JAVA类型',
  `java_field` varchar(200) DEFAULT NULL COMMENT 'JAVA字段名',
  `is_pk` char(1) DEFAULT NULL COMMENT '是否主键（1是）',
  `is_increment` char(1) DEFAULT NULL COMMENT '是否自增（1是）',
  `is_required` char(1) DEFAULT NULL COMMENT '是否必填（1是）',
  `is_insert` char(1) DEFAULT NULL COMMENT '是否为插入字段（1是）',
  `is_edit` char(1) DEFAULT NULL COMMENT '是否编辑字段（1是）',
  `is_list` char(1) DEFAULT NULL COMMENT '是否列表字段（1是）',
  `is_query` char(1) DEFAULT NULL COMMENT '是否查询字段（1是）',
  `query_type` varchar(200) DEFAULT 'EQ' COMMENT '查询方式（等于、不等于、大于、小于、范围）',
  `html_type` varchar(200) DEFAULT NULL COMMENT '显示类型（文本框、文本域、下拉框、复选框、单选框、日期控件）',
  `dict_type` varchar(200) DEFAULT '' COMMENT '字典类型',
  `sort` int(11) DEFAULT NULL COMMENT '排序',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`column_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='代码生成业务表字段';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `mall_import_row` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `batch_id` bigint(20) NOT NULL,
  `row_no` int(11) NOT NULL,
  `external_order_no` varchar(80) DEFAULT NULL,
  `raw_product_code` varchar(64) DEFAULT NULL,
  `raw_color_name` varchar(64) DEFAULT NULL,
  `raw_size_name` varchar(64) DEFAULT NULL,
  `raw_barcode` varchar(64) DEFAULT NULL,
  `raw_qty` int(11) DEFAULT NULL,
  `raw_content` text,
  `result_status` varchar(24) NOT NULL,
  `sku_id` bigint(20) DEFAULT NULL,
  `message` varchar(1000) DEFAULT NULL,
  `reprocessed_time` datetime DEFAULT NULL,
  `reprocessed_by` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_mall_import_batch` (`batch_id`),
  KEY `idx_mall_import_order` (`tenant_id`,`external_order_no`),
  KEY `idx_mall_import_status` (`batch_id`,`result_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城导入原始行与跳过记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `mall_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `external_mch_id` varchar(32) NOT NULL,
  `external_order_no` varchar(80) NOT NULL,
  `external_sale_time` datetime DEFAULT NULL,
  `merchant_id` bigint(20) DEFAULT NULL,
  `store_id` bigint(20) DEFAULT NULL,
  `salesperson_id` bigint(20) DEFAULT NULL,
  `salesperson_name` varchar(64) DEFAULT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'PENDING',
  `source_batch_id` bigint(20) DEFAULT NULL,
  `content_hash` char(64) NOT NULL,
  `version` int(11) NOT NULL DEFAULT '0',
  `close_reason` varchar(500) DEFAULT NULL,
  `cancel_reason` varchar(500) DEFAULT NULL,
  `create_by` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` bigint(20) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `closed_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mall_order_external` (`tenant_id`,`external_mch_id`,`external_order_no`),
  KEY `idx_mall_order_status` (`tenant_id`,`status`,`update_time`),
  KEY `idx_mall_order_store` (`tenant_id`,`store_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城溯源商品履约单';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `mall_order_change_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `order_id` bigint(20) NOT NULL,
  `order_item_id` bigint(20) NOT NULL,
  `before_qty` int(11) NOT NULL,
  `after_qty` int(11) NOT NULL,
  `reason` varchar(500) NOT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_mall_order_change` (`order_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城履约单数量变更审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `mall_order_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `order_id` bigint(20) NOT NULL,
  `source_row_no` int(11) DEFAULT NULL,
  `sku_id` bigint(20) NOT NULL,
  `barcode` varchar(64) NOT NULL,
  `product_code` varchar(64) NOT NULL,
  `product_name` varchar(128) NOT NULL,
  `color_name` varchar(64) NOT NULL,
  `size_name` varchar(64) NOT NULL,
  `unit_price` decimal(12,2) NOT NULL DEFAULT '0.00',
  `ordered_qty` int(11) NOT NULL,
  `shipped_qty` int(11) NOT NULL DEFAULT '0',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_mall_item_order` (`order_id`),
  KEY `idx_mall_item_sku` (`tenant_id`,`sku_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城履约单SKU明细';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `merchant` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `code` varchar(32) NOT NULL COMMENT '商家编码',
  `username` varchar(80) DEFAULT NULL COMMENT '商家老板登录账号（新账号=前缀@商家编号）',
  `name` varchar(128) NOT NULL COMMENT '商家名称',
  `contact` varchar(64) DEFAULT '' COMMENT '联系人',
  `phone` varchar(32) DEFAULT '' COMMENT '联系电话',
  `password` varchar(100) NOT NULL COMMENT '登录密码(bcrypt)',
  `failed_attempts` int(11) DEFAULT '0' COMMENT '连续失败次数',
  `locked_until` datetime DEFAULT NULL COMMENT '锁定至',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_merchant_code` (`code`),
  UNIQUE KEY `uk_merchant_username` (`username`),
  KEY `idx_merchant_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商家/客户';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `notify_bot` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `name` varchar(64) NOT NULL COMMENT '机器人名称',
  `webhook_cipher` varchar(1000) NOT NULL COMMENT 'Webhook密文',
  `scenes` varchar(500) NOT NULL DEFAULT '' COMMENT '自动通知场景，逗号分隔',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0启用 1停用',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_notify_bot_tenant_status` (`tenant_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业微信群机器人';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `notify_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `batch_no` varchar(64) DEFAULT NULL COMMENT '同一业务事件的投递批次号',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `scene` varchar(30) NOT NULL COMMENT '场景(low_balance余额不足/recharge_success充值成功/arrears欠费)',
  `channel` varchar(20) NOT NULL COMMENT '通道(wechat_mp公众号模板消息/aliyun_sms阿里云短信)',
  `target` varchar(128) NOT NULL COMMENT '触达对象(openid/手机号)',
  `principal_type` varchar(20) DEFAULT NULL COMMENT '主体类型 SYS_USER/SALESPERSON/STORE/MERCHANT',
  `principal_id` bigint(20) DEFAULT NULL COMMENT '主体ID',
  `recipient_name` varchar(64) DEFAULT NULL COMMENT '接收人名称快照',
  `title` varchar(128) DEFAULT NULL COMMENT '通知标题',
  `content` varchar(2000) DEFAULT NULL COMMENT '通知正文快照',
  `biz_type` varchar(40) DEFAULT NULL COMMENT '业务类型',
  `biz_id` varchar(64) DEFAULT NULL COMMENT '业务ID',
  `link` varchar(500) DEFAULT NULL COMMENT '站内相对链接',
  `read_time` datetime DEFAULT NULL COMMENT '站内消息已读时间',
  `template_code` varchar(64) DEFAULT NULL COMMENT '通道模板编码(短信模板码/公众号模板ID)',
  `params` varchar(1024) DEFAULT NULL COMMENT '模板变量JSON',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '状态(0成功 1失败)',
  `error` varchar(500) DEFAULT NULL COMMENT '失败原因',
  `retry_count` int(11) NOT NULL DEFAULT '0' COMMENT '重发次数',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_notify_tenant_date` (`tenant_id`,`create_time`),
  KEY `idx_notify_status` (`status`,`scene`),
  KEY `idx_notify_principal` (`tenant_id`,`channel`,`principal_type`,`principal_id`,`read_time`),
  KEY `idx_notify_batch` (`batch_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知发送日志';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `notify_mp_template` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `scene` varchar(40) NOT NULL COMMENT '通知场景',
  `template_id` varchar(128) NOT NULL COMMENT '微信订阅模板ID',
  `page` varchar(200) DEFAULT NULL COMMENT '点击跳转小程序页面',
  `title_key` varchar(40) DEFAULT NULL COMMENT '标题关键词字段',
  `content_key` varchar(40) DEFAULT NULL COMMENT '正文关键词字段',
  `time_key` varchar(40) DEFAULT NULL COMMENT '时间关键词字段',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0启用 1停用',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notify_mp_tpl_scene` (`tenant_id`,`scene`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户小程序订阅模板';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `notify_receiver` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `principal_type` varchar(20) DEFAULT NULL COMMENT '绑定主体类型；手工外部联系人为空',
  `principal_id` bigint(20) DEFAULT NULL COMMENT '绑定主体ID',
  `name` varchar(64) NOT NULL COMMENT '负责人姓名',
  `phone` varchar(32) DEFAULT NULL COMMENT '短信手机号',
  `mp_openid` varchar(128) DEFAULT NULL COMMENT '公众号openid',
  `wecom_userid` varchar(128) DEFAULT NULL COMMENT '企微成员userid',
  `channels` varchar(200) NOT NULL DEFAULT 'WECOM' COMMENT 'WECOM/WECHAT_MP/SMS多选',
  `scenes` varchar(500) NOT NULL DEFAULT 'risk_alert' COMMENT '订阅场景，逗号分隔',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0启用 1停用',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qrr_tenant_status` (`tenant_id`,`status`),
  KEY `idx_notify_receiver_principal` (`tenant_id`,`principal_type`,`principal_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='风险通知负责人';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `notify_subscribe_quota` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `binding_id` bigint(20) NOT NULL COMMENT '小程序绑定ID',
  `scene` varchar(40) NOT NULL COMMENT '通知场景',
  `template_id` varchar(128) NOT NULL DEFAULT '' COMMENT '订阅模板ID',
  `remaining` int(11) NOT NULL DEFAULT '0' COMMENT '剩余可发送次数',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notify_quota` (`tenant_id`,`binding_id`,`scene`,`template_id`),
  KEY `idx_notify_quota_binding` (`binding_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小程序订阅消息配额';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `notify_wx_binding` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `principal_type` varchar(20) NOT NULL COMMENT '主体类型',
  `principal_id` bigint(20) NOT NULL COMMENT '主体ID',
  `appid` varchar(32) NOT NULL COMMENT '小程序AppID',
  `openid_cipher` varchar(1000) NOT NULL COMMENT 'openid密文',
  `openid_hash` char(64) NOT NULL COMMENT 'openid SHA-256摘要',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0有效 1停用',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notify_wx_principal_app` (`tenant_id`,`principal_type`,`principal_id`,`appid`),
  KEY `idx_notify_wx_openid_hash` (`tenant_id`,`openid_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小程序通知身份绑定';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `pay_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `order_no` varchar(40) NOT NULL COMMENT '支付单号',
  `order_type` varchar(20) NOT NULL DEFAULT 'ITEM_RECHARGE' COMMENT 'ITEM_RECHARGE/SERVICE_RENEW',
  `package_id` bigint(20) DEFAULT NULL COMMENT '按件档位id（快照；服务续费为空）',
  `service_plan_id` bigint(20) DEFAULT NULL COMMENT '服务价格ID',
  `service_months` int(11) DEFAULT NULL COMMENT '服务时长（月）',
  `package_name` varchar(64) NOT NULL COMMENT '档位名称快照',
  `buy_qty` int(11) NOT NULL COMMENT '购买件数',
  `gift_qty` int(11) NOT NULL DEFAULT '0' COMMENT '赠送件数',
  `amount` int(11) NOT NULL COMMENT '金额(分)',
  `payer_type` varchar(10) NOT NULL DEFAULT 'tenant' COMMENT '付款方(tenant租户自付/factory厂家代付)',
  `status` varchar(10) NOT NULL DEFAULT 'pending' COMMENT '状态(pending待支付/paid已支付/closed已关闭)',
  `transaction_id` varchar(64) DEFAULT NULL COMMENT '微信支付单号(到账幂等)',
  `code_url` varchar(255) DEFAULT NULL COMMENT 'Native 二维码链接',
  `paid_time` datetime DEFAULT NULL COMMENT '支付完成时间',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pay_order_no` (`order_no`),
  UNIQUE KEY `uk_pay_transaction` (`transaction_id`),
  KEY `idx_pay_tenant_date` (`tenant_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付订单';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `platform_impersonation_log` (
  `id` bigint(20) NOT NULL COMMENT '审计ID（雪花ID）',
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000' COMMENT '平台租户',
  `platform_user_id` bigint(20) NOT NULL COMMENT '平台操作人用户ID',
  `platform_username` varchar(64) NOT NULL COMMENT '平台操作人账号',
  `target_tenant_id` varchar(20) NOT NULL COMMENT '目标企业编号',
  `target_user_id` bigint(20) NOT NULL COMMENT '目标企业用户ID',
  `target_username` varchar(64) NOT NULL COMMENT '目标企业用户账号',
  `reason` varchar(255) DEFAULT NULL COMMENT '进入原因',
  `ip` varchar(64) DEFAULT NULL COMMENT '来源IP',
  `user_agent` varchar(500) DEFAULT NULL COMMENT 'User-Agent',
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/EXITED',
  `expire_time` datetime NOT NULL COMMENT '代操作 token 到期时间',
  `logout_time` datetime DEFAULT NULL COMMENT '退出时间',
  `create_time` datetime NOT NULL COMMENT '进入时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_pil_platform_time` (`platform_user_id`,`create_time`),
  KEY `idx_pil_target_time` (`target_tenant_id`,`create_time`),
  KEY `idx_pil_status` (`status`,`expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台代操作审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `platform_user_ext` (
  `user_id` bigint(20) NOT NULL COMMENT '平台子账号用户id(sys_user)',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主=平台 000000）',
  `tenant_quota` int(11) NOT NULL DEFAULT '-1' COMMENT '开户配额（名下企业数上限；-1 不限）',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台子账号扩展（开户配额）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `product` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `code` varchar(64) NOT NULL COMMENT '货号',
  `name` varchar(128) NOT NULL COMMENT '款名',
  `category` varchar(64) DEFAULT '' COMMENT '品类',
  `subcategory` varchar(64) NOT NULL DEFAULT '' COMMENT '小类',
  `brand` varchar(64) NOT NULL DEFAULT '' COMMENT '品牌',
  `year` varchar(16) DEFAULT '' COMMENT '年份',
  `season` varchar(16) DEFAULT '' COMMENT '季节',
  `series` varchar(64) NOT NULL DEFAULT '' COMMENT '系列',
  `wave` varchar(64) NOT NULL DEFAULT '' COMMENT '波段',
  `gender` varchar(16) DEFAULT '' COMMENT '性别',
  `fabric` varchar(128) DEFAULT '' COMMENT '面料',
  `supplier` varchar(128) DEFAULT '' COMMENT '供应商',
  `retail_price` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '吊牌价',
  `source` varchar(10) DEFAULT 'manual' COMMENT '来源(manual手工/ocr/erp)',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_product_tenant_brand_code` (`tenant_id`,`brand`,`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品(款)';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `product_sku` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `product_id` bigint(20) NOT NULL COMMENT '商品id',
  `color_code` varchar(32) NOT NULL COMMENT '颜色编码',
  `color_name` varchar(64) NOT NULL COMMENT '颜色名称',
  `size_code` varchar(32) NOT NULL COMMENT '尺码编码',
  `size_name` varchar(64) NOT NULL COMMENT '尺码名称',
  `sku_code` varchar(64) DEFAULT '' COMMENT 'SKU编码',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sku_pcs` (`tenant_id`,`product_id`,`color_code`,`size_code`),
  KEY `idx_sku_product` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品SKU(色码)';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_activity` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `name` varchar(100) NOT NULL COMMENT '活动名称',
  `status` varchar(1) NOT NULL DEFAULT '0' COMMENT '状态（0草稿/1启用/2停用/3结束）',
  `claim_enabled` char(1) NOT NULL DEFAULT '1' COMMENT '是否启用领奖（0否/1是）',
  `wecom_staff_check` char(1) NOT NULL DEFAULT '0' COMMENT '是否校验顾客添加当前领奖员工 0否1是',
  `location_policy` varchar(16) NOT NULL DEFAULT 'BEST_EFFORT' COMMENT '顾客定位策略 DISABLED/BEST_EFFORT/REQUIRED',
  `mall_mode` varchar(16) NOT NULL DEFAULT 'OFF' COMMENT '商城分销检查 OFF/SHADOW/STRICT/LOOSE；V35仅OFF',
  `claim_start_time` datetime DEFAULT NULL COMMENT '领奖开始时间',
  `claim_end_time` datetime DEFAULT NULL COMMENT '领奖结束时间',
  `reward_rule` varchar(500) DEFAULT NULL COMMENT '红包规则JSON（claim_enabled=0时为空）',
  `per_user_limit` int(11) NOT NULL DEFAULT '1' COMMENT '每用户每活动限领次数',
  `budget_limit_fen` bigint(20) NOT NULL DEFAULT '0' COMMENT '预算上限（分，0=不限）',
  `budget_used_fen` bigint(20) NOT NULL DEFAULT '0' COMMENT '已发放累计（分，发放时原子累加）',
  `merchant_scope` varchar(500) DEFAULT NULL COMMENT '适用商家（空=名下全部；否则商家id逗号分隔）',
  `trace_config` varchar(500) DEFAULT NULL COMMENT '溯源展示开关JSON（brand/merchant/store/reportTime）',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0存在/2删除）',
  PRIMARY KEY (`id`),
  KEY `idx_qa_tenant_status` (`tenant_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码活动';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_add_intent` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `code_id` bigint(20) NOT NULL,
  `cycle_id` bigint(20) DEFAULT NULL COMMENT '销售周期id',
  `claim_salesperson_id` bigint(20) DEFAULT NULL COMMENT '本次加微意图对应的领奖员工',
  `unique_value` varchar(64) NOT NULL,
  `state_hash` char(64) NOT NULL COMMENT '随机state的SHA-256',
  `status` varchar(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/ADDED/EXPIRED',
  `config_id` varchar(64) DEFAULT NULL,
  `qr_url` varchar(500) DEFAULT NULL,
  `external_userid` varchar(64) DEFAULT NULL,
  `expire_time` datetime NOT NULL,
  `added_time` datetime DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qai_state_hash` (`state_hash`),
  KEY `idx_qai_code` (`tenant_id`,`code_id`,`status`),
  KEY `idx_qai_cycle` (`cycle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按溯源码创建的临时加微意图';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_batch` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `activity_id` bigint(20) NOT NULL COMMENT '所属活动',
  `batch_name` varchar(100) NOT NULL COMMENT '批次号名称（Excel 导入列）',
  `source_file` varchar(255) DEFAULT NULL COMMENT '源文件名',
  `generate_mode` varchar(10) NOT NULL DEFAULT 'excel' COMMENT '生成方式（excel/sku）',
  `trace_enabled` char(1) NOT NULL DEFAULT '1' COMMENT '是否生成溯源码（0否/1是）',
  `item_enabled` char(1) NOT NULL DEFAULT '0' COMMENT '是否生成企业单件码（0否/1是）',
  `total_rows` int(11) NOT NULL DEFAULT '0' COMMENT '总行数',
  `total_quantity` int(11) NOT NULL DEFAULT '0' COMMENT '生成溯源码总数量',
  `success_rows` int(11) NOT NULL DEFAULT '0' COMMENT '成功数',
  `fail_rows` int(11) NOT NULL DEFAULT '0' COMMENT '失败数',
  `fail_detail` text COMMENT '失败明细JSON（行号+原因）',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者（操作人）',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_qb_tenant_activity` (`tenant_id`,`activity_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码批次';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_batch_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `batch_id` bigint(20) NOT NULL,
  `activity_id` bigint(20) NOT NULL,
  `product_id` bigint(20) NOT NULL,
  `sku_id` bigint(20) NOT NULL,
  `barcode_snapshot` varchar(64) NOT NULL,
  `product_snapshot` json NOT NULL,
  `quantity` int(11) NOT NULL,
  `seq_len` int(11) DEFAULT NULL COMMENT '溯源序号长度（仅单件码为空）',
  `item_seq_start` bigint(20) DEFAULT NULL COMMENT '企业条码序号起',
  `item_seq_end` bigint(20) DEFAULT NULL COMMENT '企业条码序号止',
  `item_seq_len` int(11) DEFAULT NULL COMMENT '单件码序号长度',
  `seq_start` bigint(20) DEFAULT NULL COMMENT '溯源全局序号起（仅单件码为空）',
  `seq_end` bigint(20) DEFAULT NULL COMMENT '溯源全局序号止（仅单件码为空）',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qbi_batch` (`batch_id`),
  KEY `idx_qbi_sku` (`tenant_id`,`sku_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='批次SKU发码明细与商品快照';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_claim_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `code_id` bigint(20) NOT NULL COMMENT '唯一码id',
  `cycle_id` bigint(20) DEFAULT NULL COMMENT '销售周期id',
  `bind_id` bigint(20) DEFAULT NULL COMMENT '企微绑定id',
  `customer_id` bigint(20) DEFAULT NULL COMMENT '顾客身份id',
  `claim_salesperson_id` bigint(20) DEFAULT NULL COMMENT '本次领取时的归属店员id',
  `wecom_staff_result` varchar(32) DEFAULT NULL COMMENT '当前员工企微校验结果',
  `external_userid_hash` char(64) DEFAULT NULL COMMENT '领奖顾客external_userid哈希',
  `unique_value` varchar(64) NOT NULL COMMENT '唯一值',
  `activity_id` bigint(20) NOT NULL COMMENT '所属活动',
  `external_userid` varchar(128) DEFAULT NULL COMMENT '企微 external_userid（脱敏）',
  `amount_fen` int(11) DEFAULT NULL COMMENT '金额（分）',
  `prize_id` bigint(20) DEFAULT NULL COMMENT '奖项id',
  `prize_name` varchar(64) DEFAULT NULL COMMENT '奖项名称快照',
  `channel` varchar(20) DEFAULT NULL COMMENT '发放通道（wework_redpack企微红包/wx_transfer商家转账/mock）',
  `channel_order_no` varchar(128) DEFAULT NULL COMMENT '通道单号',
  `status` varchar(1) NOT NULL COMMENT '状态（0成功/1失败）',
  `fail_reason` varchar(255) DEFAULT NULL COMMENT '失败原因',
  `success_uk` varchar(80) NOT NULL COMMENT '成功防重键（成功=唯一值；失败=F+随机串，应用层生成）',
  `create_time` datetime DEFAULT NULL COMMENT '领取时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qcl_success` (`success_uk`),
  KEY `idx_qcl_tenant_activity` (`tenant_id`,`activity_id`),
  KEY `idx_qcl_code` (`code_id`),
  KEY `idx_qcl_create_time` (`tenant_id`,`create_time`),
  KEY `idx_qcl_status` (`tenant_id`,`status`),
  KEY `idx_qcl_tenant_user_hash` (`tenant_id`,`external_userid_hash`),
  KEY `idx_qcl_bind` (`bind_id`),
  KEY `idx_qcl_claim_owner` (`claim_salesperson_id`),
  KEY `idx_qcl_cycle` (`cycle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码领取记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_claim_owner_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `code_id` bigint(20) NOT NULL COMMENT '溯源码id',
  `report_order_no` varchar(64) DEFAULT NULL COMMENT '销售单号快照',
  `old_salesperson_id` bigint(20) DEFAULT NULL COMMENT '原归属店员id',
  `new_salesperson_id` bigint(20) DEFAULT NULL COMMENT '新归属店员id',
  `owner_source` varchar(20) NOT NULL DEFAULT 'MANUAL_FIX',
  `change_reason` varchar(255) NOT NULL COMMENT '补录或改派原因',
  `operator_id` bigint(20) DEFAULT NULL COMMENT '后台操作人id',
  `operator_name` varchar(64) DEFAULT NULL COMMENT '后台操作人',
  `trace_no` varchar(64) NOT NULL COMMENT '同批操作追踪号',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qcol_tenant_code` (`tenant_id`,`code_id`,`id`),
  KEY `idx_qcol_order` (`tenant_id`,`report_order_no`,`id`),
  KEY `idx_qcol_trace` (`trace_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='溯源码领奖归属补录改派审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_code_cycle` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `code_id` bigint(20) NOT NULL COMMENT '溯源码id',
  `cycle_no` int(11) NOT NULL COMMENT '同一码内从1递增的销售轮次',
  `order_id` bigint(20) NOT NULL COMMENT '销售单id',
  `order_item_id` bigint(20) NOT NULL COMMENT '销售明细id',
  `order_qrcode_id` bigint(20) NOT NULL COMMENT '销售单-码关联id',
  `status` varchar(16) NOT NULL DEFAULT 'REPORTED' COMMENT 'REPORTED/CLAIMED/RETURNED',
  `reward_outcome` varchar(16) DEFAULT NULL COMMENT 'NONE/FAILED/SUCCESS',
  `report_salesperson_id` bigint(20) DEFAULT NULL COMMENT '唯一上报/归属店员id',
  `report_merchant_id` bigint(20) DEFAULT NULL COMMENT '上报时商家快照',
  `report_store_id` bigint(20) DEFAULT NULL COMMENT '上报时门店快照',
  `report_operator_type` varchar(20) DEFAULT NULL COMMENT '提交人类型',
  `report_operator_id` bigint(20) DEFAULT NULL COMMENT '提交人id',
  `report_operator_name` varchar(64) DEFAULT NULL COMMENT '提交人名称',
  `report_time` datetime DEFAULT NULL COMMENT '上报时间',
  `return_id` bigint(20) DEFAULT NULL COMMENT '退货单id',
  `return_order_no` varchar(64) DEFAULT NULL COMMENT '退货单号',
  `return_time` datetime DEFAULT NULL COMMENT '退货时间',
  `baseline_flag` char(1) NOT NULL DEFAULT '0' COMMENT '是否历史基线周期',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qcc_code_cycle` (`code_id`,`cycle_no`),
  UNIQUE KEY `uk_qcc_order_qrcode` (`order_qrcode_id`),
  KEY `idx_qcc_order` (`tenant_id`,`order_id`),
  KEY `idx_qcc_staff_time` (`tenant_id`,`report_salesperson_id`,`report_time`),
  KEY `idx_qcc_return` (`return_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='溯源码销售周期';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_code_operation_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `code_id` bigint(20) NOT NULL,
  `cycle_id` bigint(20) DEFAULT NULL,
  `action` varchar(32) NOT NULL COMMENT 'MANUAL_REACTIVATE等',
  `reason` varchar(500) NOT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qcol_code` (`tenant_id`,`code_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='溯源码人工操作审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_item_sequence` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '企业租户号',
  `barcode` varchar(64) NOT NULL COMMENT '商品条码',
  `current_value` bigint(20) NOT NULL DEFAULT '0' COMMENT '当前已分配最大序号',
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qis_tenant_barcode` (`tenant_id`,`barcode`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业+商品条码单件码发号序列';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_location_record` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `code_id` bigint(20) NOT NULL,
  `cycle_id` bigint(20) DEFAULT NULL,
  `activity_id` bigint(20) DEFAULT NULL,
  `bind_id` bigint(20) DEFAULT NULL,
  `customer_id` bigint(20) DEFAULT NULL,
  `scan_log_id` bigint(20) DEFAULT NULL,
  `purpose` varchar(16) NOT NULL DEFAULT 'CLAIM' COMMENT '用途，当前固定 CLAIM',
  `status` varchar(16) NOT NULL COMMENT 'AUTHORIZED/DENIED/TIMEOUT/UNSUPPORTED',
  `latitude` decimal(10,3) DEFAULT NULL COMMENT '降精度纬度，最多3位小数',
  `longitude` decimal(11,3) DEFAULT NULL COMMENT '降精度经度，最多3位小数',
  `accuracy_m` int(11) DEFAULT NULL COMMENT '定位精度，米',
  `location_time` datetime DEFAULT NULL COMMENT '服务端接收定位时间',
  `ip` varchar(64) DEFAULT NULL,
  `user_agent` varchar(500) DEFAULT NULL,
  `fail_reason` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qlr_code` (`tenant_id`,`code_id`,`create_time`),
  KEY `idx_qlr_claim_check` (`tenant_id`,`cycle_id`,`bind_id`,`status`,`create_time`),
  KEY `idx_qlr_customer` (`tenant_id`,`customer_id`,`create_time`),
  KEY `idx_qlr_retention` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='顾客领奖定位与授权失败记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_payment_event` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `event_id` varchar(128) NOT NULL COMMENT '微信回调事件id',
  `event_type` varchar(64) DEFAULT NULL,
  `mch_bill_no` varchar(64) DEFAULT NULL COMMENT '商户转账单号',
  `channel_status` varchar(40) DEFAULT NULL,
  `process_status` varchar(20) NOT NULL DEFAULT 'RECEIVED' COMMENT 'RECEIVED/PROCESSED',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qwpe_tenant_event` (`tenant_id`,`event_id`),
  KEY `idx_qwpe_bill` (`mch_bill_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='微信支付回调事件幂等记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_payment_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `code_id` bigint(20) NOT NULL,
  `cycle_id` bigint(20) DEFAULT NULL COMMENT '销售周期id',
  `unique_value` varchar(64) NOT NULL,
  `activity_id` bigint(20) NOT NULL,
  `bind_id` bigint(20) NOT NULL,
  `user_hash` char(64) NOT NULL COMMENT 'external_userid稳定哈希',
  `mch_billno` varchar(32) DEFAULT NULL COMMENT '本地事务内按发放单ID回填',
  `amount_fen` int(11) NOT NULL,
  `prize_id` bigint(20) DEFAULT NULL COMMENT '奖项id',
  `prize_name` varchar(64) DEFAULT NULL COMMENT '奖项名称快照',
  `channel` varchar(20) NOT NULL DEFAULT 'wework_redpack',
  `mch_id` varchar(32) DEFAULT NULL COMMENT '支付单固化商户号',
  `appid` varchar(64) DEFAULT NULL COMMENT '支付单固化收款AppID',
  `transfer_mode` varchar(20) DEFAULT NULL COMMENT '支付单固化转账模式',
  `channel_status` varchar(40) DEFAULT NULL COMMENT '微信渠道原始状态',
  `package_info` varchar(1024) DEFAULT NULL COMMENT '用户确认收款package，仅对当前顾客返回',
  `customer_id` bigint(20) DEFAULT NULL COMMENT '领取顾客身份id',
  `authorization_id` varchar(128) DEFAULT NULL COMMENT '免确认授权id',
  `status` varchar(16) NOT NULL COMMENT 'PROCESSING/UNKNOWN/SUCCESS/FAILED',
  `channel_order_no` varchar(128) DEFAULT NULL,
  `fail_code` varchar(64) DEFAULT NULL,
  `fail_reason` varchar(500) DEFAULT NULL,
  `query_count` int(11) NOT NULL DEFAULT '0',
  `last_query_time` datetime DEFAULT NULL,
  `next_query_time` datetime DEFAULT NULL,
  `request_time` datetime DEFAULT NULL,
  `success_time` datetime DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qpo_mch_billno` (`mch_billno`),
  KEY `idx_qpo_tenant_activity` (`tenant_id`,`activity_id`,`status`),
  KEY `idx_qpo_code` (`code_id`),
  KEY `idx_qpo_user_activity` (`tenant_id`,`activity_id`,`user_hash`,`status`),
  KEY `idx_qpo_next_query` (`status`,`next_query_time`),
  KEY `idx_qpo_prize` (`prize_id`),
  KEY `idx_qpo_channel_query` (`tenant_id`,`channel_status`,`next_query_time`),
  KEY `idx_qpo_cycle` (`cycle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企微红包发放单（原商户单号幂等查询）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_print_template` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `name` varchar(100) NOT NULL,
  `width_mm` decimal(6,2) NOT NULL DEFAULT '40.00',
  `height_mm` decimal(6,2) NOT NULL DEFAULT '30.00',
  `margin_mm` decimal(5,2) NOT NULL DEFAULT '2.00',
  `qr_size_mm` decimal(6,2) NOT NULL DEFAULT '18.00',
  `layout` varchar(20) NOT NULL DEFAULT 'qr_left',
  `font_size_pt` decimal(4,1) NOT NULL DEFAULT '7.0',
  `show_fields` varchar(500) NOT NULL,
  `design_json` mediumtext COMMENT '可视化标签布局JSON',
  `footer_text` varchar(200) DEFAULT NULL,
  `is_default` char(1) NOT NULL DEFAULT '0',
  `create_by` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` bigint(20) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qpt_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业单列溯源标签模板';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_prize` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `activity_id` bigint(20) NOT NULL COMMENT '活动id',
  `name` varchar(64) NOT NULL COMMENT '奖项名称',
  `amount_type` varchar(10) NOT NULL COMMENT '金额方式(fixed/random)',
  `amount_fen` int(11) DEFAULT NULL COMMENT '固定金额（分）',
  `min_fen` int(11) DEFAULT NULL COMMENT '随机最小金额（分）',
  `max_fen` int(11) DEFAULT NULL COMMENT '随机最大金额（分）',
  `probability_bp` int(11) NOT NULL DEFAULT '0' COMMENT '概率（万分比，普通奖项合计≤10000）',
  `total_qty` int(11) NOT NULL DEFAULT '0' COMMENT '总份数',
  `occupied_qty` int(11) NOT NULL DEFAULT '0' COMMENT '已预占份数（成功/处理中/未知）',
  `is_fallback` char(1) NOT NULL DEFAULT '0' COMMENT '是否保底奖（0否1是）',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '状态（0正常1停用）',
  `sort_no` int(11) NOT NULL DEFAULT '0' COMMENT '排序',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qp_activity` (`tenant_id`,`activity_id`,`status`),
  KEY `idx_qp_fallback` (`activity_id`,`is_fallback`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码活动奖项与库存';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_risk_action` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `alert_id` bigint(20) NOT NULL,
  `event_id` bigint(20) DEFAULT NULL,
  `action` varchar(32) NOT NULL COMMENT 'CREATE/APPEND/NOTIFY/RELEASE/LINK/VIEW',
  `detail` varchar(1000) DEFAULT NULL,
  `operator_type` varchar(16) DEFAULT NULL COMMENT 'SYSTEM/ADMIN/LINK',
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `ip` varchar(64) DEFAULT NULL,
  `user_agent` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qraa_alert` (`tenant_id`,`alert_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='风险预警操作审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_risk_alert` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `type` varchar(16) NOT NULL COMMENT 'CODE/STAFF/STORE',
  `target_id` bigint(20) NOT NULL,
  `target_name` varchar(128) DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/RELEASED',
  `open_key` varchar(120) DEFAULT NULL COMMENT 'OPEN时唯一，解除置空',
  `threshold_count` int(11) NOT NULL,
  `trigger_count` int(11) NOT NULL,
  `window_start` datetime DEFAULT NULL,
  `actions` varchar(200) NOT NULL,
  `notify_channels` varchar(200) NOT NULL,
  `first_notify_time` datetime DEFAULT NULL,
  `last_notify_time` datetime DEFAULT NULL,
  `sms_escalated_time` datetime DEFAULT NULL,
  `read_time` datetime DEFAULT NULL,
  `release_time` datetime DEFAULT NULL,
  `release_reason` varchar(500) DEFAULT NULL,
  `release_source` varchar(16) DEFAULT NULL COMMENT 'ADMIN/LINK',
  `release_operator_id` bigint(20) DEFAULT NULL,
  `release_operator_name` varchar(64) DEFAULT NULL,
  `release_ip` varchar(64) DEFAULT NULL,
  `release_user_agent` varchar(500) DEFAULT NULL,
  `token_hash` char(64) DEFAULT NULL,
  `token_expire_time` datetime DEFAULT NULL,
  `token_used_time` datetime DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qra_open_key` (`open_key`),
  UNIQUE KEY `uk_qra_token_hash` (`token_hash`),
  KEY `idx_qra_tenant_status` (`tenant_id`,`status`,`create_time`),
  KEY `idx_qra_type_target` (`tenant_id`,`type`,`target_id`,`create_time`),
  KEY `idx_qra_notify` (`status`,`first_notify_time`,`sms_escalated_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='售后风险预警';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_risk_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `code_enabled` char(1) NOT NULL DEFAULT '1' COMMENT '码维度启用',
  `code_threshold` int(11) NOT NULL DEFAULT '2' COMMENT '触发次数',
  `code_window_days` int(11) NOT NULL DEFAULT '0' COMMENT '0=自上次解除后累计',
  `code_actions` varchar(200) NOT NULL DEFAULT 'NOTIFY,FREEZE_CODE_CLAIM',
  `staff_enabled` char(1) NOT NULL DEFAULT '1',
  `staff_threshold` int(11) NOT NULL DEFAULT '2',
  `staff_window_days` int(11) NOT NULL DEFAULT '30',
  `staff_actions` varchar(200) NOT NULL DEFAULT 'NOTIFY,FREEZE_STAFF_COMMISSION',
  `store_enabled` char(1) NOT NULL DEFAULT '0',
  `store_threshold` int(11) NOT NULL DEFAULT '5',
  `store_window_days` int(11) NOT NULL DEFAULT '30',
  `store_actions` varchar(200) NOT NULL DEFAULT 'NOTIFY',
  `notify_channels` varchar(200) NOT NULL DEFAULT 'IN_APP,WECOM' COMMENT 'IN_APP必选，WECOM/WECHAT_MP/SMS可选',
  `sms_escalation_minutes` int(11) NOT NULL DEFAULT '30' COMMENT '0=关闭短信升级',
  `handle_token_hours` int(11) NOT NULL DEFAULT '24',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qrc_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='售后风险规则';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_risk_delivery` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `alert_id` bigint(20) NOT NULL,
  `recipient_id` bigint(20) DEFAULT NULL,
  `channel` varchar(20) NOT NULL COMMENT 'WECOM/WECHAT_MP/SMS',
  `target` varchar(160) DEFAULT NULL COMMENT 'userid/openid/手机号',
  `status` char(1) NOT NULL COMMENT '0成功 1失败',
  `error` varchar(500) DEFAULT NULL,
  `escalation` char(1) NOT NULL DEFAULT '0' COMMENT '是否短信升级',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qrd_alert` (`tenant_id`,`alert_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='风险通知逐人逐通道投递';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_risk_event` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `code_id` bigint(20) NOT NULL,
  `cycle_id` bigint(20) NOT NULL,
  `unique_value` varchar(64) NOT NULL,
  `staff_id` bigint(20) DEFAULT NULL,
  `staff_name` varchar(64) DEFAULT NULL,
  `merchant_id` bigint(20) DEFAULT NULL,
  `merchant_name` varchar(128) DEFAULT NULL,
  `store_id` bigint(20) DEFAULT NULL,
  `store_name` varchar(128) DEFAULT NULL,
  `order_id` bigint(20) DEFAULT NULL,
  `order_no` varchar(64) DEFAULT NULL,
  `return_id` bigint(20) NOT NULL,
  `return_no` varchar(64) DEFAULT NULL,
  `payment_id` bigint(20) DEFAULT NULL,
  `reward_amount_fen` int(11) DEFAULT NULL,
  `occurred_time` datetime NOT NULL COMMENT '退货发生时间',
  `code_alert_id` bigint(20) DEFAULT NULL,
  `staff_alert_id` bigint(20) DEFAULT NULL,
  `store_alert_id` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qre_cycle` (`cycle_id`),
  KEY `idx_qre_code_time` (`tenant_id`,`code_id`,`occurred_time`),
  KEY `idx_qre_staff_time` (`tenant_id`,`staff_id`,`occurred_time`),
  KEY `idx_qre_store_time` (`tenant_id`,`store_id`,`occurred_time`),
  KEY `idx_qre_return` (`return_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成功领奖后退货风险事件';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_scan_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业；非法码能定位活动归属时填该租户，否则填解析上下文租户）',
  `code_id` bigint(20) DEFAULT NULL COMMENT '匹配的唯一码id（非法码为空）',
  `cycle_id` bigint(20) DEFAULT NULL COMMENT '扫码时最新销售周期id',
  `customer_id` bigint(20) DEFAULT NULL COMMENT '已识别的顾客身份id',
  `unique_value` varchar(64) DEFAULT NULL COMMENT '唯一值（解析成功时）',
  `raw_value` varchar(500) DEFAULT NULL COMMENT '扫码原始串',
  `scene` varchar(20) NOT NULL COMMENT '场景（store_report门店报销售/claim顾客领奖页）',
  `result` varchar(10) NOT NULL COMMENT '结果（normal正常/abnormal异常）',
  `reason` varchar(200) DEFAULT NULL COMMENT '异常原因（非法sign/状态不符/时间窗等）',
  `scanner_type` varchar(20) NOT NULL COMMENT '扫码人类型（staff店员/anonymous匿名/wework企微用户）',
  `scanner_id` varchar(64) DEFAULT NULL COMMENT '扫码人标识（店员id/企微external_userid脱敏）',
  `ip` varchar(64) DEFAULT NULL COMMENT '来源IP',
  `user_agent` varchar(500) DEFAULT NULL COMMENT 'UA',
  `create_time` datetime DEFAULT NULL COMMENT '扫码时间',
  PRIMARY KEY (`id`),
  KEY `idx_qsl_tenant_time` (`tenant_id`,`create_time`),
  KEY `idx_qsl_code` (`code_id`),
  KEY `idx_qsl_scene_time` (`tenant_id`,`scene`,`create_time`),
  KEY `idx_qsl_result_time` (`tenant_id`,`result`,`create_time`),
  KEY `idx_qsl_cycle` (`cycle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码扫码记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_secret` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `secret_enc` varchar(255) NOT NULL COMMENT 'HMAC 密钥（AES 加密存储，不落明文）',
  `version` int(11) NOT NULL DEFAULT '1' COMMENT '密钥版本（轮换+1）',
  `status` varchar(1) NOT NULL DEFAULT '0' COMMENT '状态（0正常/1停用）',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qs_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业活码HMAC密钥';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_trace_sequence` (
  `id` tinyint(4) NOT NULL,
  `current_value` bigint(20) NOT NULL DEFAULT '0',
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全平台溯源码发号序列';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `qrcode_trace_sequence` VALUES (1,0,'2026-12-31 20:22:33');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_transfer_auth` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `customer_id` bigint(20) DEFAULT NULL COMMENT '顾客身份id',
  `external_userid_hash` char(64) NOT NULL COMMENT 'external_userid SHA-256',
  `mch_id` varchar(32) NOT NULL COMMENT '商户号',
  `appid` varchar(64) NOT NULL COMMENT '收款AppID',
  `scene_id` varchar(64) DEFAULT NULL COMMENT '转账场景ID',
  `out_authorization_no` varchar(64) NOT NULL COMMENT '商户授权单号',
  `authorization_id` varchar(128) DEFAULT NULL COMMENT '微信授权id',
  `channel_status` varchar(40) NOT NULL COMMENT '渠道授权状态',
  `request_time` datetime DEFAULT NULL,
  `success_time` datetime DEFAULT NULL,
  `expire_time` datetime DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qwta_out_no` (`out_authorization_no`),
  KEY `idx_qwta_lookup` (`tenant_id`,`mch_id`,`appid`,`external_userid_hash`,`scene_id`,`channel_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新版商家转账免确认授权';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_unique_code` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `unique_value` varchar(64) DEFAULT NULL COMMENT '平台溯源码（仅单件码时为空，全表唯一）',
  `barcode` varchar(64) NOT NULL COMMENT '商品条码',
  `item_code` varchar(96) DEFAULT NULL COMMENT '企业单件码（企业内唯一）',
  `item_seq_num` bigint(20) DEFAULT NULL COMMENT '企业条码序号',
  `item_seq_len` int(11) DEFAULT NULL COMMENT '单件码序号实际长度',
  `product_id` bigint(20) DEFAULT NULL COMMENT '商品id（新码必填）',
  `sku_id` bigint(20) DEFAULT NULL COMMENT 'SKU id（新码必填）',
  `batch_item_id` bigint(20) DEFAULT NULL COMMENT '批次SKU行id',
  `seq_num` bigint(20) DEFAULT NULL COMMENT '平台溯源全局序号（仅单件码为空）',
  `seq_len` int(11) DEFAULT NULL COMMENT '溯源序号实际长度（仅单件码为空）',
  `activity_id` bigint(20) NOT NULL COMMENT '所属活动',
  `batch_id` bigint(20) NOT NULL COMMENT '所属批次',
  `status` varchar(1) NOT NULL DEFAULT '0' COMMENT '状态（0未上报/1已上报/2已领奖）',
  `current_cycle_id` bigint(20) DEFAULT NULL COMMENT '最新销售周期id',
  `report_order_no` varchar(64) DEFAULT NULL COMMENT '上报销售单号',
  `report_merchant_id` bigint(20) DEFAULT NULL COMMENT '最近上报商家id',
  `report_store_id` bigint(20) DEFAULT NULL COMMENT '最近上报门店id',
  `report_operator_type` varchar(20) DEFAULT NULL COMMENT '提交人类型 merchant/store/staff',
  `report_operator_id` bigint(20) DEFAULT NULL COMMENT '提交人id',
  `report_operator_name` varchar(64) DEFAULT NULL COMMENT '提交时展示名',
  `claim_salesperson_id` bigint(20) DEFAULT NULL COMMENT '领奖归属店员id',
  `claim_owner_source` varchar(20) DEFAULT NULL COMMENT 'SELF/STORE_DEFAULT/SELECTED/BACKFILL/MANUAL_FIX',
  `claim_owner_assigned_by` bigint(20) DEFAULT NULL COMMENT '归属分配操作人id',
  `claim_owner_assigned_time` datetime DEFAULT NULL COMMENT '归属分配时间',
  `report_time` datetime DEFAULT NULL COMMENT '上报时间',
  `claim_user` varchar(128) DEFAULT NULL COMMENT '领奖人标识（脱敏）',
  `claim_amount` int(11) DEFAULT NULL COMMENT '领奖金额（分）',
  `claim_time` datetime DEFAULT NULL COMMENT '领奖时间',
  `claim_inflight_no` varchar(32) DEFAULT NULL COMMENT '发放锁：当前商户单号',
  `claim_bind_id` bigint(20) DEFAULT NULL COMMENT '本次领奖绑定id',
  `return_flag` char(1) NOT NULL DEFAULT '0' COMMENT '是否存在未撤销退货/作废标记',
  `return_time` datetime DEFAULT NULL COMMENT '最近退货标记时间',
  `return_order_no` varchar(64) DEFAULT NULL COMMENT '退货/作废单号',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_quc_value` (`unique_value`),
  UNIQUE KEY `uk_quc_tenant_item` (`tenant_id`,`item_code`),
  KEY `idx_quc_tenant_barcode` (`tenant_id`,`barcode`),
  KEY `idx_quc_tenant_activity` (`tenant_id`,`activity_id`,`status`),
  KEY `idx_quc_batch` (`batch_id`),
  KEY `idx_quc_sku_status` (`tenant_id`,`sku_id`,`status`),
  KEY `idx_quc_batch_item` (`batch_item_id`),
  KEY `idx_quc_report_order` (`report_order_no`),
  KEY `idx_quc_create_time` (`tenant_id`,`create_time`),
  KEY `idx_quc_claim_inflight` (`claim_inflight_no`),
  KEY `idx_quc_tenant_item_barcode` (`tenant_id`,`barcode`,`item_seq_num`),
  KEY `idx_quc_claim_owner` (`tenant_id`,`claim_salesperson_id`),
  KEY `idx_quc_current_cycle` (`current_cycle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码唯一码';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_wework_bind` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_id` bigint(20) DEFAULT NULL COMMENT '顾客身份id',
  `intent_id` bigint(20) DEFAULT NULL,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `code_id` bigint(20) NOT NULL COMMENT '唯一码id',
  `unique_value` varchar(64) NOT NULL COMMENT '唯一值（冗余便于排查）',
  `external_userid` varchar(64) NOT NULL COMMENT '企微外部联系人id',
  `external_userid_hash` char(64) DEFAULT NULL,
  `bind_source` varchar(20) NOT NULL DEFAULT 'LEGACY' COMMENT 'ADD_EVENT/OAUTH_EXISTING/MOCK/LEGACY',
  `verified` char(1) NOT NULL DEFAULT '1' COMMENT '是否已验证企微关系',
  `contact_userid` varchar(64) DEFAULT NULL COMMENT '接待成员userid',
  `openid_enc` varchar(500) DEFAULT NULL COMMENT '转换后的微信openid（AES）',
  `openid_error` varchar(200) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `last_seen_time` datetime DEFAULT NULL COMMENT '最近识别时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qwb_intent` (`intent_id`),
  KEY `idx_qwb_code` (`code_id`),
  KEY `idx_qwb_tenant_user` (`tenant_id`,`external_userid`),
  KEY `idx_qwb_user_hash` (`tenant_id`,`external_userid_hash`),
  KEY `idx_qwb_code_user` (`tenant_id`,`code_id`,`external_userid_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活码企微绑定（加企微回调留痕）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `qrcode_wework_customer` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `external_userid` varchar(128) NOT NULL COMMENT '企微外部联系人id（受控展示）',
  `external_userid_hash` char(64) NOT NULL COMMENT 'external_userid 的 SHA-256',
  `unionid_enc` text COMMENT '微信开放平台unionid（AES加密）',
  `unionid_hash` char(64) DEFAULT NULL COMMENT 'unionid SHA-256',
  `unionid_appid` varchar(64) DEFAULT NULL COMMENT 'unionid所属开放平台应用AppID',
  `unionid_fetch_time` datetime DEFAULT NULL COMMENT '最近一次获取unionid时间',
  `openid_enc` varchar(500) DEFAULT NULL COMMENT '微信openid（AES加密）',
  `openid_error` varchar(200) DEFAULT NULL COMMENT '最近一次openid转换失败原因',
  `nickname` varchar(128) DEFAULT NULL COMMENT '企微昵称（可得时保存）',
  `remark` varchar(255) DEFAULT NULL COMMENT '企微备注（可得时保存）',
  `contact_userid` varchar(64) DEFAULT NULL COMMENT '最近接待成员userid',
  `relation_status` varchar(20) NOT NULL DEFAULT 'ADDED' COMMENT 'ADDED/UNKNOWN，不虚构实时删除状态',
  `first_bind_time` datetime DEFAULT NULL COMMENT '首次加微时间',
  `last_seen_time` datetime DEFAULT NULL COMMENT '最近一次识别时间',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_qwwc_tenant_hash` (`tenant_id`,`external_userid_hash`),
  KEY `idx_qwwc_tenant_user` (`tenant_id`,`external_userid`),
  KEY `idx_qwwc_unionid_hash` (`tenant_id`,`unionid_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业微信顾客身份';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `recharge_package` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(64) NOT NULL COMMENT '档位名称',
  `buy_qty` int(11) NOT NULL COMMENT '购买件数',
  `gift_qty` int(11) NOT NULL DEFAULT '0' COMMENT '赠送件数',
  `price` decimal(10,2) NOT NULL COMMENT '售价(元)',
  `sort` int(11) NOT NULL DEFAULT '0' COMMENT '排序',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '状态(0上架/1下架)',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COMMENT='充值档位';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `recharge_package` VALUES (1,'体验包',1000,100,50.00,1,'0','2026-12-31 20:22:30',NULL),(2,'标准包',5000,800,240.00,2,'0','2026-12-31 20:22:30',NULL),(3,'批量包',20000,5000,900.00,3,'0','2026-12-31 20:22:30',NULL);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_import_batch` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL COMMENT '租户编号',
  `batch_no` varchar(40) NOT NULL COMMENT '导入批次号',
  `file_name` varchar(255) DEFAULT NULL COMMENT '原始文件名',
  `status` varchar(16) NOT NULL DEFAULT 'PROCESSING' COMMENT 'PROCESSING/SUCCESS/FAILED',
  `total_rows` int(11) NOT NULL DEFAULT '0' COMMENT '数据行数',
  `order_count` int(11) NOT NULL DEFAULT '0' COMMENT '本次新增订单数',
  `duplicate_count` int(11) NOT NULL DEFAULT '0' COMMENT '幂等跳过订单数',
  `error_count` int(11) NOT NULL DEFAULT '0' COMMENT '错误行数',
  `skipped_rows` int(11) NOT NULL DEFAULT '0',
  `skipped_quantity` int(11) NOT NULL DEFAULT '0',
  `error_message` varchar(2000) DEFAULT NULL COMMENT '批次级失败原因',
  `operator_id` bigint(20) DEFAULT NULL COMMENT '操作人系统用户ID',
  `operator_name` varchar(64) DEFAULT NULL COMMENT '操作人姓名快照',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sib_batch_no` (`tenant_id`,`batch_no`),
  KEY `idx_sib_tenant_time` (`tenant_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城销售补报批次';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_import_error` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `batch_id` bigint(20) NOT NULL,
  `row_no` int(11) DEFAULT NULL COMMENT 'Excel 行号（含表头）',
  `external_order_no` varchar(80) DEFAULT NULL,
  `unique_value` varchar(512) DEFAULT NULL COMMENT '原始溯源码或URL，截断保存',
  `error_message` varchar(1000) NOT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_sie_batch` (`tenant_id`,`batch_id`,`row_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城销售补报错误行';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `store_id` bigint(20) NOT NULL COMMENT '门店id',
  `warehouse_id` bigint(20) DEFAULT NULL COMMENT '实际发货仓库id',
  `merchant_id` bigint(20) DEFAULT NULL COMMENT '商家id；企业仓库单为空',
  `order_no` varchar(32) NOT NULL COMMENT '单号',
  `request_id` varchar(64) NOT NULL COMMENT '幂等键(客户端生成)',
  `external_order_no` varchar(80) DEFAULT NULL COMMENT '外部商城订单号',
  `external_mch_id` varchar(32) DEFAULT NULL COMMENT '外部商城主体/商户ID',
  `external_payload_hash` char(64) DEFAULT NULL COMMENT '外部订单规范化内容SHA-256',
  `import_batch_id` bigint(20) DEFAULT NULL COMMENT '商城补报批次ID',
  `mall_order_id` bigint(20) DEFAULT NULL COMMENT '商城履约单id',
  `warehouse_shipment_id` bigint(20) DEFAULT NULL COMMENT '仓库出库单id',
  `status` varchar(20) NOT NULL DEFAULT 'submitted' COMMENT '状态(submitted/partial_returned/voided)',
  `source` varchar(10) NOT NULL DEFAULT 'scan' COMMENT '来源(scan/ocr)',
  `business_channel` varchar(16) NOT NULL DEFAULT 'STORE' COMMENT '业务渠道(STORE门店/WAREHOUSE仓库/MALL商城补报)',
  `report_channel` varchar(16) DEFAULT NULL COMMENT '上报方式(MANUAL/API)',
  `report_operator_type` varchar(20) DEFAULT NULL COMMENT '上报操作人身份',
  `report_operator_id` bigint(20) DEFAULT NULL COMMENT '上报操作人ID',
  `report_operator_name` varchar(64) DEFAULT NULL COMMENT '上报操作人姓名快照',
  `total_qty` int(11) NOT NULL DEFAULT '0' COMMENT '总件数',
  `total_amount` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '总金额(吊牌价口径)',
  `returned_qty` int(11) NOT NULL DEFAULT '0' COMMENT '已退总件数',
  `biz_date` date NOT NULL COMMENT '业务日期',
  `external_sale_time` datetime DEFAULT NULL COMMENT '外部商城销售时间',
  `erp_sync_status` varchar(10) DEFAULT 'none' COMMENT 'ERP同步(none/pending/success/error)',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_tenant_request` (`tenant_id`,`request_id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  UNIQUE KEY `uk_order_external` (`tenant_id`,`external_mch_id`,`external_order_no`),
  KEY `idx_order_store_date` (`store_id`,`biz_date`),
  KEY `idx_order_tenant_date` (`tenant_id`,`biz_date`),
  KEY `idx_order_import_batch` (`import_batch_id`),
  KEY `idx_order_external_sale_time` (`external_sale_time`),
  KEY `idx_order_channel_date` (`tenant_id`,`business_channel`,`biz_date`),
  KEY `idx_sale_mall_order` (`tenant_id`,`mall_order_id`),
  KEY `idx_sale_warehouse` (`tenant_id`,`warehouse_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='销售单';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_order_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `order_id` bigint(20) NOT NULL COMMENT '销售单id',
  `sku_id` bigint(20) NOT NULL COMMENT 'SKU id',
  `barcode` varchar(64) NOT NULL COMMENT '条码快照',
  `product_code` varchar(64) NOT NULL COMMENT '货号快照',
  `product_name` varchar(128) NOT NULL COMMENT '款名快照',
  `color_name` varchar(64) NOT NULL COMMENT '颜色快照',
  `size_name` varchar(64) NOT NULL COMMENT '尺码快照',
  `qty` int(11) NOT NULL COMMENT '数量',
  `returned_qty` int(11) NOT NULL DEFAULT '0' COMMENT '已退数量',
  `unit_price` decimal(12,2) NOT NULL COMMENT '吊牌价快照',
  `amount` decimal(12,2) NOT NULL COMMENT '金额(qty*unit_price)',
  PRIMARY KEY (`id`),
  KEY `idx_item_order` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='销售明细';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_order_qrcode` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `order_id` bigint(20) NOT NULL COMMENT '销售单id',
  `item_id` bigint(20) NOT NULL COMMENT '销售明细id',
  `code_id` bigint(20) NOT NULL COMMENT '唯一码id',
  `unique_value` varchar(64) NOT NULL COMMENT '唯一值（冗余便于排查）',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_soq_order` (`order_id`),
  KEY `idx_soq_item` (`item_id`),
  KEY `idx_soq_code` (`code_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='销售单-活码关联';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_order_salesperson` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `order_id` bigint(20) NOT NULL COMMENT '销售单id',
  `salesperson_id` bigint(20) NOT NULL COMMENT '店员id',
  `salesperson_name` varchar(64) NOT NULL COMMENT '店员姓名快照',
  PRIMARY KEY (`id`),
  KEY `idx_sos_order` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='销售单-店员';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_return_code` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `return_id` bigint(20) NOT NULL COMMENT '退货单id',
  `return_item_id` bigint(20) NOT NULL COMMENT '退货明细id',
  `order_id` bigint(20) NOT NULL COMMENT '原销售单id',
  `order_item_id` bigint(20) NOT NULL COMMENT '原销售明细id',
  `code_id` bigint(20) NOT NULL COMMENT '溯源码id',
  `cycle_id` bigint(20) NOT NULL COMMENT '被退回的销售周期id',
  `unique_value` varchar(64) NOT NULL COMMENT '码值冗余',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_src_cycle` (`cycle_id`),
  KEY `idx_src_return` (`tenant_id`,`return_id`),
  KEY `idx_src_code` (`code_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退货单-具体溯源码';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_return_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `return_id` bigint(20) NOT NULL COMMENT '退货单id',
  `order_item_id` bigint(20) NOT NULL COMMENT '原销售明细id',
  `sku_id` bigint(20) NOT NULL COMMENT 'SKU id(快照)',
  `barcode` varchar(64) NOT NULL COMMENT '条码快照',
  `product_code` varchar(64) NOT NULL COMMENT '货号快照',
  `product_name` varchar(128) NOT NULL COMMENT '款名快照',
  `color_name` varchar(64) NOT NULL COMMENT '颜色快照',
  `size_name` varchar(64) NOT NULL COMMENT '尺码快照',
  `qty` int(11) NOT NULL COMMENT '退货数量',
  `amount` decimal(12,2) NOT NULL COMMENT '退货金额(qty*unit_price)',
  PRIMARY KEY (`id`),
  KEY `idx_ritem_return` (`tenant_id`,`return_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退货明细';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sale_return_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `order_id` bigint(20) NOT NULL COMMENT '原销售单id',
  `return_no` varchar(32) NOT NULL COMMENT '退货单号',
  `request_id` varchar(64) NOT NULL COMMENT '幂等键(客户端生成)',
  `type` varchar(10) NOT NULL COMMENT '类型(partial部分退/void整单作废)',
  `total_qty` int(11) NOT NULL DEFAULT '0' COMMENT '退货总件数',
  `total_amount` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '退货总金额',
  `reason` varchar(255) DEFAULT NULL COMMENT '退货原因',
  `operator_type` varchar(20) DEFAULT NULL COMMENT '退货操作人身份',
  `operator_id` bigint(20) DEFAULT NULL COMMENT '退货操作人ID',
  `operator_name` varchar(64) DEFAULT NULL COMMENT '退货操作人姓名快照',
  `erp_sync_status` varchar(10) DEFAULT 'none' COMMENT 'ERP同步(none/pending/success/error)',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_return_tenant_request` (`tenant_id`,`request_id`),
  UNIQUE KEY `uk_return_no` (`return_no`),
  KEY `idx_return_order` (`tenant_id`,`order_id`),
  KEY `idx_return_tenant_date` (`tenant_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退货单';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `salesperson` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `store_id` bigint(20) NOT NULL COMMENT '所属门店id',
  `name` varchar(64) NOT NULL COMMENT '姓名',
  `wecom_userid` varchar(128) DEFAULT NULL COMMENT '企业微信成员userid',
  `mall_distribution_id` varchar(64) DEFAULT NULL COMMENT '第三方商城分销员ID',
  `wecom_qr_url` varchar(512) DEFAULT NULL COMMENT '员工联系我二维码兜底地址',
  `password` varchar(100) DEFAULT NULL COMMENT '店员密码(bcrypt，空=不可登录)',
  `is_default` char(1) DEFAULT '0' COMMENT '是否默认店员（0否 1是）',
  `failed_attempts` int(11) DEFAULT '0' COMMENT '连续失败次数',
  `locked_until` datetime DEFAULT NULL COMMENT '锁定至',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sp_store_name` (`store_id`,`name`),
  UNIQUE KEY `uk_sp_mall_distribution` (`tenant_id`,`mall_distribution_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店员/营业员';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sku_barcode` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `sku_id` bigint(20) NOT NULL COMMENT 'SKU id',
  `barcode` varchar(64) NOT NULL COMMENT '条码',
  `barcode_type` varchar(10) DEFAULT 'code128' COMMENT '码制(code128/ean13)',
  `is_primary` char(1) DEFAULT '0' COMMENT '是否主条码',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_barcode_tenant` (`tenant_id`,`barcode`),
  KEY `idx_barcode_sku` (`sku_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU条码';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_commission_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `enabled` char(1) NOT NULL DEFAULT '0' COMMENT '0停用 1启用',
  `rate` decimal(5,2) NOT NULL DEFAULT '5.00' COMMENT '百分比，如5.00',
  `settle_days` int(11) NOT NULL DEFAULT '7' COMMENT '账期天数',
  `channels` varchar(200) NOT NULL DEFAULT 'OFFLINE_WECHAT' COMMENT 'WX_TRANSFER/OFFLINE_WECHAT/OFFLINE_ALIPAY/OFFLINE_BANK/OFFLINE_CASH',
  `wx_scene_id` varchar(64) DEFAULT NULL COMMENT '店员佣金独立转账场景ID',
  `wx_scene_report` text COMMENT '可选场景报备JSON',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scc_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店员佣金租户配置';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_commission_deduction` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `recovery_id` bigint(20) NOT NULL,
  `commission_id` bigint(20) DEFAULT NULL COMMENT '自动抵扣的新佣金；线下收回为空',
  `salesperson_id` bigint(20) NOT NULL,
  `type` varchar(16) NOT NULL COMMENT 'AUTO/OFFLINE',
  `amount_fen` int(11) NOT NULL,
  `request_no` varchar(64) DEFAULT NULL COMMENT '线下登记幂等号',
  `transaction_no` varchar(128) DEFAULT NULL,
  `voucher_url` varchar(500) DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scd_recovery_commission` (`recovery_id`,`commission_id`),
  UNIQUE KEY `uk_scd_request` (`tenant_id`,`request_no`),
  KEY `idx_scd_staff` (`tenant_id`,`salesperson_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='佣金追回与抵扣明细';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_commission_record` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `cycle_id` bigint(20) NOT NULL COMMENT '销售周期，一个周期最多一条正向佣金',
  `code_id` bigint(20) DEFAULT NULL,
  `unique_value` varchar(64) DEFAULT NULL,
  `order_id` bigint(20) NOT NULL,
  `order_item_id` bigint(20) NOT NULL,
  `order_no` varchar(64) DEFAULT NULL,
  `return_id` bigint(20) DEFAULT NULL,
  `return_time` datetime DEFAULT NULL,
  `salesperson_id` bigint(20) DEFAULT NULL,
  `salesperson_name` varchar(64) DEFAULT NULL,
  `merchant_id` bigint(20) DEFAULT NULL,
  `merchant_name` varchar(128) DEFAULT NULL,
  `store_id` bigint(20) DEFAULT NULL,
  `store_name` varchar(128) DEFAULT NULL,
  `product_code` varchar(64) DEFAULT NULL,
  `product_name` varchar(128) DEFAULT NULL,
  `color_name` varchar(64) DEFAULT NULL,
  `size_name` varchar(64) DEFAULT NULL,
  `barcode` varchar(64) DEFAULT NULL,
  `tag_price` decimal(12,2) NOT NULL DEFAULT '0.00',
  `rate` decimal(5,2) NOT NULL,
  `amount_fen` int(11) NOT NULL COMMENT '应计佣金，分',
  `deducted_fen` int(11) NOT NULL DEFAULT '0' COMMENT '已用于追回抵扣的金额',
  `status` varchar(16) NOT NULL COMMENT 'PENDING/AVAILABLE/FROZEN/PAYING/PAID/CANCELLED',
  `expected_settle_time` datetime DEFAULT NULL,
  `available_time` datetime DEFAULT NULL,
  `status_reason` varchar(500) DEFAULT NULL,
  `payout_order_id` bigint(20) DEFAULT NULL,
  `paid_time` datetime DEFAULT NULL,
  `cancel_time` datetime DEFAULT NULL,
  `cancel_reason` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scr_cycle` (`cycle_id`),
  KEY `idx_scr_tenant_staff_status` (`tenant_id`,`salesperson_id`,`status`,`expected_settle_time`),
  KEY `idx_scr_order` (`tenant_id`,`order_id`),
  KEY `idx_scr_payout` (`payout_order_id`),
  KEY `idx_scr_return` (`return_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店员佣金正向台账';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_commission_recovery` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `commission_id` bigint(20) NOT NULL COMMENT '原已付佣金',
  `cycle_id` bigint(20) NOT NULL,
  `salesperson_id` bigint(20) NOT NULL,
  `return_id` bigint(20) DEFAULT NULL,
  `amount_fen` int(11) NOT NULL COMMENT '应追回金额',
  `recovered_fen` int(11) NOT NULL DEFAULT '0',
  `outstanding_fen` int(11) NOT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/PARTIAL/SETTLED',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scr_recovery_commission` (`commission_id`),
  KEY `idx_scr_recovery_staff` (`tenant_id`,`salesperson_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='付款后退货产生的待追回佣金';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_payout_audit` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `payout_id` bigint(20) NOT NULL,
  `action` varchar(32) NOT NULL,
  `detail` varchar(1000) DEFAULT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_spa_payout` (`tenant_id`,`payout_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='佣金付款操作审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_payout_event` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `event_id` varchar(64) NOT NULL,
  `payout_no` varchar(64) NOT NULL,
  `event_type` varchar(64) DEFAULT NULL,
  `channel_status` varchar(40) DEFAULT NULL,
  `process_status` varchar(16) NOT NULL DEFAULT 'RECEIVED',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_spe_event` (`tenant_id`,`event_id`),
  KEY `idx_spe_payout` (`payout_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店员转账回调事件幂等';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_payout_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `payout_id` bigint(20) NOT NULL,
  `commission_id` bigint(20) NOT NULL,
  `amount_fen` int(11) NOT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_spi_payout_commission` (`payout_id`,`commission_id`),
  KEY `idx_spi_commission` (`commission_id`),
  KEY `idx_spi_payout` (`payout_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='付款单佣金明细';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_payout_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `payout_no` varchar(64) NOT NULL COMMENT '全局唯一商户付款单号，SP前缀',
  `request_no` varchar(64) NOT NULL COMMENT '操作员请求幂等号',
  `salesperson_id` bigint(20) NOT NULL,
  `salesperson_name` varchar(64) DEFAULT NULL,
  `channel` varchar(24) NOT NULL COMMENT 'WX_TRANSFER/OFFLINE_WECHAT/OFFLINE_ALIPAY/OFFLINE_BANK/OFFLINE_CASH',
  `amount_fen` int(11) NOT NULL,
  `status` varchar(16) NOT NULL COMMENT 'CREATED/PROCESSING/UNKNOWN/SUCCESS/FAILED',
  `receive_binding_id` bigint(20) DEFAULT NULL,
  `appid` varchar(64) DEFAULT NULL,
  `mch_id` varchar(32) DEFAULT NULL,
  `channel_order_no` varchar(128) DEFAULT NULL,
  `fail_code` varchar(64) DEFAULT NULL,
  `fail_reason` varchar(500) DEFAULT NULL,
  `query_count` int(11) NOT NULL DEFAULT '0',
  `last_query_time` datetime DEFAULT NULL,
  `next_query_time` datetime DEFAULT NULL,
  `request_time` datetime DEFAULT NULL,
  `success_time` datetime DEFAULT NULL,
  `transaction_no` varchar(128) DEFAULT NULL COMMENT '线下流水号',
  `voucher_url` varchar(500) DEFAULT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_spo_no` (`payout_no`),
  UNIQUE KEY `uk_spo_tenant_request` (`tenant_id`,`request_no`),
  KEY `idx_spo_staff` (`tenant_id`,`salesperson_id`,`create_time`),
  KEY `idx_spo_status_query` (`status`,`next_query_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店员佣金付款单';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `staff_receive_binding` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `salesperson_id` bigint(20) NOT NULL,
  `appid` varchar(64) NOT NULL,
  `openid_cipher` varchar(512) NOT NULL,
  `openid_hash` char(64) NOT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'BOUND' COMMENT 'BOUND/UNBOUND',
  `bind_source` varchar(24) NOT NULL DEFAULT 'MINI_PROGRAM',
  `bind_time` datetime DEFAULT NULL,
  `unbind_time` datetime DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_srb_staff_app` (`tenant_id`,`salesperson_id`,`appid`),
  UNIQUE KEY `uk_srb_openid` (`tenant_id`,`appid`,`openid_hash`),
  KEY `idx_srb_staff` (`salesperson_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店员微信收款身份绑定';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `store` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `merchant_id` bigint(20) DEFAULT NULL COMMENT '所属商家id；仓库为空',
  `org_type` varchar(16) NOT NULL DEFAULT 'STORE' COMMENT '组织类型(STORE门店/WAREHOUSE企业仓库)',
  `code` varchar(32) NOT NULL COMMENT '门店编码',
  `name` varchar(128) NOT NULL COMMENT '门店名称',
  `contact_name` varchar(64) DEFAULT NULL COMMENT '仓库联系人',
  `contact_phone` varchar(32) DEFAULT NULL COMMENT '仓库联系电话',
  `province` varchar(32) DEFAULT '' COMMENT '省',
  `city` varchar(32) DEFAULT '' COMMENT '市',
  `district` varchar(32) DEFAULT '' COMMENT '区县',
  `address` varchar(255) DEFAULT '' COMMENT '详细地址',
  `lng` decimal(10,6) DEFAULT NULL COMMENT '经度',
  `lat` decimal(10,6) DEFAULT NULL COMMENT '纬度',
  `password` varchar(100) DEFAULT NULL COMMENT '门店登录密码；仓库为空',
  `account_salesperson_id` bigint(20) DEFAULT NULL COMMENT '店长账号默认领奖归属店员',
  `failed_attempts` int(11) DEFAULT '0' COMMENT '连续失败次数',
  `locked_until` datetime DEFAULT NULL COMMENT '锁定至',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_store_code` (`code`),
  KEY `idx_store_tenant` (`tenant_id`),
  KEY `idx_store_merchant` (`merchant_id`),
  KEY `idx_store_org_type` (`tenant_id`,`org_type`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_client` (
  `id` bigint(20) NOT NULL COMMENT 'id',
  `client_id` varchar(64) DEFAULT NULL COMMENT '客户端id',
  `client_key` varchar(32) DEFAULT NULL COMMENT '客户端key',
  `client_secret` varchar(255) DEFAULT NULL COMMENT '客户端秘钥',
  `grant_type` varchar(255) DEFAULT NULL COMMENT '授权类型',
  `device_type` varchar(32) DEFAULT NULL COMMENT '设备类型',
  `active_timeout` int(11) DEFAULT '1800' COMMENT 'token活跃超时时间',
  `timeout` int(11) DEFAULT '604800' COMMENT 'token固定超时',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统授权表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_client` VALUES (1,'e5cd7e4891bf95d1d19206ce24a7b32e','pc','pc123','password,social','pc',1800,604800,'0','0',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29'),(2,'428a8310cd442757ae699df5d894f051','app','app123','password,sms,social','android',1800,604800,'0','0',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_config` (
  `config_id` bigint(20) NOT NULL COMMENT '参数主键',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `config_name` varchar(100) DEFAULT '' COMMENT '参数名称',
  `config_key` varchar(100) DEFAULT '' COMMENT '参数键名',
  `config_value` varchar(500) DEFAULT '' COMMENT '参数键值',
  `config_type` char(1) DEFAULT 'N' COMMENT '系统内置（Y是 N否）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`config_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='参数配置表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_config` VALUES (1,'000000','主框架页-默认皮肤样式名称','sys.index.skinName','skin-blue','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'蓝色 skin-blue、绿色 skin-green、紫色 skin-purple、红色 skin-red、黄色 skin-yellow'),(2,'000000','用户管理-账号初始密码','sys.user.initPassword','123456','Y',103,1,'2026-12-31 20:22:29',NULL,NULL,'初始化密码 123456'),(3,'000000','主框架页-侧边栏主题','sys.index.sideTheme','theme-dark','Y',103,1,'2026-12-31 20:22:29',NULL,NULL,'深色主题theme-dark，浅色主题theme-light'),(5,'000000','账号自助-是否开启用户注册功能','sys.account.registerUser','false','Y',103,1,'2026-12-31 20:22:29',NULL,NULL,'是否开启注册用户功能（true开启，false关闭）'),(11,'000000','OSS预览列表资源开关','sys.oss.previewListResource','true','Y',103,1,'2026-12-31 20:22:29',NULL,NULL,'true:开启, false:关闭'),(900001,'000000','演示模式','fawrs.demo.mode','off','N',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'off关闭/readonly只读/reset可写+每日重置'),(900002,'000000','演示租户列表','fawrs.demo.tenants','100001,100002','N',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'逗号分隔的演示租户号'),(900003,'000000','演示重置时刻','fawrs.demo.reset-time','04:00','N',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'reset 模式下每日自动重置时刻（HH:mm）'),(900004,'000000','演示只读账号','fawrs.demo.readonly-users','demo','N',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'逗号分隔用户名；清单内账号写操作一律403（独立于演示模式开关始终生效）'),(900005,'000000','租户到期提醒天数','fawrs.tenant.expiry-remind-days','7','N',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'企业到期前 N 天登录横幅提醒（0=关闭提醒）'),(900006,'000000','租户到期自动停用','fawrs.tenant.expiry-auto-disable','1','N',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'1=定时巡检到期企业自动停用；0=仅框架登录拦截'),(900007,'000000','新企业默认试用天数','fawrs.subscription.default-trial-days','15','N',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'新增企业默认可修改的试用天数，0=不赠送'),(900008,'000000','企业续费宽限期天数','fawrs.subscription.renew-grace-days','7','N',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'到期后允许后台管理员登录续费的天数');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_dept` (
  `dept_id` bigint(20) NOT NULL COMMENT '部门id',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `parent_id` bigint(20) DEFAULT '0' COMMENT '父部门id',
  `ancestors` varchar(500) DEFAULT '' COMMENT '祖级列表',
  `dept_name` varchar(30) DEFAULT '' COMMENT '部门名称',
  `dept_category` varchar(100) DEFAULT NULL COMMENT '部门类别编码',
  `order_num` int(4) DEFAULT '0' COMMENT '显示顺序',
  `leader` bigint(20) DEFAULT NULL COMMENT '负责人',
  `phone` varchar(11) DEFAULT NULL COMMENT '联系电话',
  `email` varchar(50) DEFAULT NULL COMMENT '邮箱',
  `status` char(1) DEFAULT '0' COMMENT '部门状态（0正常 1停用）',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='部门表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_dept` VALUES (100,'000000',0,'0','平台公司',NULL,0,NULL,NULL,'','0','0',103,1,'2026-12-31 20:22:27',NULL,NULL);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_dict_data` (
  `dict_code` bigint(20) NOT NULL COMMENT '字典编码',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `dict_sort` int(4) DEFAULT '0' COMMENT '字典排序',
  `dict_label` varchar(100) DEFAULT '' COMMENT '字典标签',
  `dict_value` varchar(100) DEFAULT '' COMMENT '字典键值',
  `dict_type` varchar(100) DEFAULT '' COMMENT '字典类型',
  `css_class` varchar(100) DEFAULT NULL COMMENT '样式属性（其他样式扩展）',
  `list_class` varchar(100) DEFAULT NULL COMMENT '表格回显样式',
  `is_default` char(1) DEFAULT 'N' COMMENT '是否默认（Y是 N否）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`dict_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字典数据表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_dict_data` VALUES (1,'000000',1,'男','0','sys_user_sex','','','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'性别男'),(2,'000000',2,'女','1','sys_user_sex','','','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'性别女'),(3,'000000',3,'未知','2','sys_user_sex','','','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'性别未知'),(4,'000000',1,'显示','0','sys_show_hide','','primary','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'显示菜单'),(5,'000000',2,'隐藏','1','sys_show_hide','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'隐藏菜单'),(6,'000000',1,'正常','0','sys_normal_disable','','primary','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'正常状态'),(7,'000000',2,'停用','1','sys_normal_disable','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'停用状态'),(12,'000000',1,'是','Y','sys_yes_no','','primary','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'系统默认是'),(13,'000000',2,'否','N','sys_yes_no','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'系统默认否'),(14,'000000',1,'通知','1','sys_notice_type','','warning','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'通知'),(15,'000000',2,'公告','2','sys_notice_type','','success','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'公告'),(16,'000000',1,'正常','0','sys_notice_status','','primary','Y',103,1,'2026-12-31 20:22:28',NULL,NULL,'正常状态'),(17,'000000',2,'关闭','1','sys_notice_status','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'关闭状态'),(18,'000000',1,'新增','1','sys_oper_type','','info','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'新增操作'),(19,'000000',2,'修改','2','sys_oper_type','','info','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'修改操作'),(20,'000000',3,'删除','3','sys_oper_type','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'删除操作'),(21,'000000',4,'授权','4','sys_oper_type','','primary','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'授权操作'),(22,'000000',5,'导出','5','sys_oper_type','','warning','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'导出操作'),(23,'000000',6,'导入','6','sys_oper_type','','warning','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'导入操作'),(24,'000000',7,'强退','7','sys_oper_type','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'强退操作'),(25,'000000',8,'生成代码','8','sys_oper_type','','warning','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'生成操作'),(26,'000000',9,'清空数据','9','sys_oper_type','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'清空操作'),(27,'000000',1,'成功','0','sys_common_status','','primary','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'正常状态'),(28,'000000',2,'失败','1','sys_common_status','','danger','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'停用状态'),(29,'000000',99,'其他','0','sys_oper_type','','info','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'其他操作'),(30,'000000',0,'密码认证','password','sys_grant_type','el-check-tag','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'密码认证'),(31,'000000',0,'短信认证','sms','sys_grant_type','el-check-tag','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'短信认证'),(32,'000000',0,'邮件认证','email','sys_grant_type','el-check-tag','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'邮件认证'),(33,'000000',0,'小程序认证','xcx','sys_grant_type','el-check-tag','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'小程序认证'),(34,'000000',0,'三方登录认证','social','sys_grant_type','el-check-tag','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'三方登录认证'),(35,'000000',0,'PC','pc','sys_device_type','','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'PC'),(36,'000000',0,'安卓','android','sys_device_type','','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'安卓'),(37,'000000',0,'iOS','ios','sys_device_type','','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'iOS'),(38,'000000',0,'小程序','xcx','sys_device_type','','default','N',103,1,'2026-12-31 20:22:28',NULL,NULL,'小程序');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_dict_type` (
  `dict_id` bigint(20) NOT NULL COMMENT '字典主键',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `dict_name` varchar(100) DEFAULT '' COMMENT '字典名称',
  `dict_type` varchar(100) DEFAULT '' COMMENT '字典类型',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`dict_id`),
  UNIQUE KEY `tenant_id` (`tenant_id`,`dict_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字典类型表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_dict_type` VALUES (1,'000000','用户性别','sys_user_sex',103,1,'2026-12-31 20:22:28',NULL,NULL,'用户性别列表'),(2,'000000','菜单状态','sys_show_hide',103,1,'2026-12-31 20:22:28',NULL,NULL,'菜单状态列表'),(3,'000000','系统开关','sys_normal_disable',103,1,'2026-12-31 20:22:28',NULL,NULL,'系统开关列表'),(6,'000000','系统是否','sys_yes_no',103,1,'2026-12-31 20:22:28',NULL,NULL,'系统是否列表'),(7,'000000','通知类型','sys_notice_type',103,1,'2026-12-31 20:22:28',NULL,NULL,'通知类型列表'),(8,'000000','通知状态','sys_notice_status',103,1,'2026-12-31 20:22:28',NULL,NULL,'通知状态列表'),(9,'000000','操作类型','sys_oper_type',103,1,'2026-12-31 20:22:28',NULL,NULL,'操作类型列表'),(10,'000000','系统状态','sys_common_status',103,1,'2026-12-31 20:22:28',NULL,NULL,'登录状态列表'),(11,'000000','授权类型','sys_grant_type',103,1,'2026-12-31 20:22:28',NULL,NULL,'认证授权类型'),(12,'000000','设备类型','sys_device_type',103,1,'2026-12-31 20:22:28',NULL,NULL,'客户端设备类型');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_logininfor` (
  `info_id` bigint(20) NOT NULL COMMENT '访问ID',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `user_name` varchar(50) DEFAULT '' COMMENT '用户账号',
  `client_key` varchar(32) DEFAULT '' COMMENT '客户端',
  `device_type` varchar(32) DEFAULT '' COMMENT '设备类型',
  `ipaddr` varchar(128) DEFAULT '' COMMENT '登录IP地址',
  `login_location` varchar(255) DEFAULT '' COMMENT '登录地点',
  `browser` varchar(50) DEFAULT '' COMMENT '浏览器类型',
  `os` varchar(50) DEFAULT '' COMMENT '操作系统',
  `status` char(1) DEFAULT '0' COMMENT '登录状态（0成功 1失败）',
  `msg` varchar(255) DEFAULT '' COMMENT '提示消息',
  `login_time` datetime DEFAULT NULL COMMENT '访问时间',
  PRIMARY KEY (`info_id`),
  KEY `idx_sys_logininfor_s` (`status`),
  KEY `idx_sys_logininfor_lt` (`login_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统访问记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_menu` (
  `menu_id` bigint(20) NOT NULL COMMENT '菜单ID',
  `menu_name` varchar(50) NOT NULL COMMENT '菜单名称',
  `parent_id` bigint(20) DEFAULT '0' COMMENT '父菜单ID',
  `order_num` int(4) DEFAULT '0' COMMENT '显示顺序',
  `path` varchar(200) DEFAULT '' COMMENT '路由地址',
  `component` varchar(255) DEFAULT NULL COMMENT '组件路径',
  `query_param` varchar(255) DEFAULT NULL COMMENT '路由参数',
  `is_frame` int(1) DEFAULT '1' COMMENT '是否为外链（0是 1否）',
  `is_cache` int(1) DEFAULT '0' COMMENT '是否缓存（0缓存 1不缓存）',
  `menu_type` char(1) DEFAULT '' COMMENT '菜单类型（M目录 C菜单 F按钮）',
  `visible` char(1) DEFAULT '0' COMMENT '显示状态（0显示 1隐藏）',
  `status` char(1) DEFAULT '0' COMMENT '菜单状态（0正常 1停用）',
  `perms` varchar(100) DEFAULT NULL COMMENT '权限标识',
  `icon` varchar(100) DEFAULT '#' COMMENT '菜单图标',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT '' COMMENT '备注',
  PRIMARY KEY (`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='菜单权限表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_menu` VALUES (1,'系统管理',0,1,'system',NULL,'',1,0,'M','0','0','','system',103,1,'2026-12-31 20:22:27',NULL,NULL,'系统管理目录'),(2,'系统监控',0,3,'monitor',NULL,'',1,0,'M','0','0','','monitor',103,1,'2026-12-31 20:22:27',NULL,NULL,'系统监控目录'),(3,'系统工具',0,4,'tool',NULL,'',1,0,'M','0','0','','tool',103,1,'2026-12-31 20:22:27',NULL,NULL,'系统工具目录'),(6,'企业管理',0,2,'tenant',NULL,'',1,0,'M','0','0','','chart',103,1,'2026-12-31 20:22:27',NULL,NULL,'企业管理目录'),(100,'用户管理',1,1,'user','system/user/index','',1,0,'C','0','0','system:user:list','user',103,1,'2026-12-31 20:22:27',NULL,NULL,'用户管理菜单'),(101,'角色管理',1,2,'role','system/role/index','',1,0,'C','0','0','system:role:list','peoples',103,1,'2026-12-31 20:22:27',NULL,NULL,'角色管理菜单'),(102,'菜单管理',1,3,'menu','system/menu/index','',1,0,'C','0','0','system:menu:list','tree-table',103,1,'2026-12-31 20:22:27',NULL,NULL,'菜单管理菜单'),(103,'部门管理',1,4,'dept','system/dept/index','',1,0,'C','0','0','system:dept:list','tree',103,1,'2026-12-31 20:22:27',NULL,NULL,'部门管理菜单'),(104,'岗位管理',1,5,'post','system/post/index','',1,0,'C','0','0','system:post:list','post',103,1,'2026-12-31 20:22:27',NULL,NULL,'岗位管理菜单'),(105,'字典管理',1,6,'dict','system/dict/index','',1,0,'C','0','0','system:dict:list','dict',103,1,'2026-12-31 20:22:27',NULL,NULL,'字典管理菜单'),(106,'参数设置',1,7,'config','system/config/index','',1,0,'C','0','0','system:config:list','edit',103,1,'2026-12-31 20:22:27',NULL,NULL,'参数设置菜单'),(107,'通知公告',1,8,'notice','system/notice/index','',1,0,'C','0','0','system:notice:list','message',103,1,'2026-12-31 20:22:27',NULL,NULL,'通知公告菜单'),(108,'日志管理',1,9,'log','','',1,0,'M','0','0','','log',103,1,'2026-12-31 20:22:27',NULL,NULL,'日志管理菜单'),(109,'在线用户',2,1,'online','monitor/online/index','',1,0,'C','0','0','monitor:online:list','online',103,1,'2026-12-31 20:22:27',NULL,NULL,'在线用户菜单'),(113,'缓存监控',2,5,'cache','monitor/cache/index','',1,0,'C','0','0','monitor:cache:list','redis',103,1,'2026-12-31 20:22:27',NULL,NULL,'缓存监控菜单'),(115,'代码生成',3,2,'gen','tool/gen/index','',1,0,'C','0','0','tool:gen:list','code',103,1,'2026-12-31 20:22:27',NULL,NULL,'代码生成菜单'),(116,'修改生成配置',3,2,'gen-edit/index/:tableId','tool/gen/editTable','',1,1,'C','1','0','tool:gen:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,'/tool/gen'),(117,'Admin监控',2,5,'Admin','monitor/admin/index','',1,0,'C','1','0','monitor:admin:list','dashboard',103,1,'2026-12-31 20:22:27',NULL,NULL,'Admin监控菜单'),(118,'文件管理',1,10,'oss','system/oss/index','',1,0,'C','0','0','system:oss:list','upload',103,1,'2026-12-31 20:22:27',NULL,NULL,'文件管理菜单'),(120,'任务调度中心',2,6,'snailjob','monitor/snailjob/index','',1,0,'C','1','0','monitor:snailjob:list','job',103,1,'2026-12-31 20:22:27',NULL,NULL,'SnailJob控制台菜单'),(121,'企业管理',6,1,'tenant','system/tenant/index','',1,0,'C','0','0','system:tenant:list','list',103,1,'2026-12-31 20:22:27',NULL,NULL,'企业管理菜单'),(122,'功能权限套餐',6,2,'tenantPackage','system/tenantPackage/index','',1,0,'C','0','0','system:tenantPackage:list','form',103,1,'2026-12-31 20:22:27',NULL,NULL,'租户套餐管理菜单'),(123,'客户端管理',1,11,'client','system/client/index','',1,0,'C','0','0','system:client:list','international',103,1,'2026-12-31 20:22:27',NULL,NULL,'客户端管理菜单'),(130,'分配用户',1,2,'role-auth/user/:roleId','system/role/authUser','',1,1,'C','1','0','system:role:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,'/system/role'),(131,'分配角色',1,1,'user-auth/role/:userId','system/user/authRole','',1,1,'C','1','0','system:user:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,'/system/user'),(132,'字典数据',1,6,'dict-data/index/:dictId','system/dict/data','',1,1,'C','1','0','system:dict:list','#',103,1,'2026-12-31 20:22:27',NULL,NULL,'/system/dict'),(133,'文件配置管理',1,10,'oss-config/index','system/oss/config','',1,1,'C','1','0','system:ossConfig:list','#',103,1,'2026-12-31 20:22:27',NULL,NULL,'/system/oss'),(500,'操作日志',108,1,'operlog','monitor/operlog/index','',1,0,'C','0','0','monitor:operlog:list','form',103,1,'2026-12-31 20:22:27',NULL,NULL,'操作日志菜单'),(501,'登录日志',108,2,'logininfor','monitor/logininfor/index','',1,0,'C','0','0','monitor:logininfor:list','logininfor',103,1,'2026-12-31 20:22:27',NULL,NULL,'登录日志菜单'),(1001,'用户查询',100,1,'','','',1,0,'F','0','0','system:user:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1002,'用户新增',100,2,'','','',1,0,'F','0','0','system:user:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1003,'用户修改',100,3,'','','',1,0,'F','0','0','system:user:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1004,'用户删除',100,4,'','','',1,0,'F','0','0','system:user:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1005,'用户导出',100,5,'','','',1,0,'F','0','0','system:user:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1006,'用户导入',100,6,'','','',1,0,'F','0','0','system:user:import','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1007,'重置密码',100,7,'','','',1,0,'F','0','0','system:user:resetPwd','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1008,'角色查询',101,1,'','','',1,0,'F','0','0','system:role:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1009,'角色新增',101,2,'','','',1,0,'F','0','0','system:role:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1010,'角色修改',101,3,'','','',1,0,'F','0','0','system:role:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1011,'角色删除',101,4,'','','',1,0,'F','0','0','system:role:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1012,'角色导出',101,5,'','','',1,0,'F','0','0','system:role:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1013,'菜单查询',102,1,'','','',1,0,'F','0','0','system:menu:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1014,'菜单新增',102,2,'','','',1,0,'F','0','0','system:menu:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1015,'菜单修改',102,3,'','','',1,0,'F','0','0','system:menu:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1016,'菜单删除',102,4,'','','',1,0,'F','0','0','system:menu:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1017,'部门查询',103,1,'','','',1,0,'F','0','0','system:dept:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1018,'部门新增',103,2,'','','',1,0,'F','0','0','system:dept:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1019,'部门修改',103,3,'','','',1,0,'F','0','0','system:dept:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1020,'部门删除',103,4,'','','',1,0,'F','0','0','system:dept:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1021,'岗位查询',104,1,'','','',1,0,'F','0','0','system:post:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1022,'岗位新增',104,2,'','','',1,0,'F','0','0','system:post:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1023,'岗位修改',104,3,'','','',1,0,'F','0','0','system:post:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1024,'岗位删除',104,4,'','','',1,0,'F','0','0','system:post:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1025,'岗位导出',104,5,'','','',1,0,'F','0','0','system:post:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1026,'字典查询',105,1,'#','','',1,0,'F','0','0','system:dict:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1027,'字典新增',105,2,'#','','',1,0,'F','0','0','system:dict:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1028,'字典修改',105,3,'#','','',1,0,'F','0','0','system:dict:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1029,'字典删除',105,4,'#','','',1,0,'F','0','0','system:dict:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1030,'字典导出',105,5,'#','','',1,0,'F','0','0','system:dict:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1031,'参数查询',106,1,'#','','',1,0,'F','0','0','system:config:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1032,'参数新增',106,2,'#','','',1,0,'F','0','0','system:config:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1033,'参数修改',106,3,'#','','',1,0,'F','0','0','system:config:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1034,'参数删除',106,4,'#','','',1,0,'F','0','0','system:config:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1035,'参数导出',106,5,'#','','',1,0,'F','0','0','system:config:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1036,'公告查询',107,1,'#','','',1,0,'F','0','0','system:notice:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1037,'公告新增',107,2,'#','','',1,0,'F','0','0','system:notice:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1038,'公告修改',107,3,'#','','',1,0,'F','0','0','system:notice:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1039,'公告删除',107,4,'#','','',1,0,'F','0','0','system:notice:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1040,'操作查询',500,1,'#','','',1,0,'F','0','0','monitor:operlog:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1041,'操作删除',500,2,'#','','',1,0,'F','0','0','monitor:operlog:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1042,'日志导出',500,4,'#','','',1,0,'F','0','0','monitor:operlog:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1043,'登录查询',501,1,'#','','',1,0,'F','0','0','monitor:logininfor:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1044,'登录删除',501,2,'#','','',1,0,'F','0','0','monitor:logininfor:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1045,'日志导出',501,3,'#','','',1,0,'F','0','0','monitor:logininfor:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1046,'在线查询',109,1,'#','','',1,0,'F','0','0','monitor:online:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1047,'批量强退',109,2,'#','','',1,0,'F','0','0','monitor:online:batchLogout','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1048,'单条强退',109,3,'#','','',1,0,'F','0','0','monitor:online:forceLogout','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1050,'账户解锁',501,4,'#','','',1,0,'F','0','0','monitor:logininfor:unlock','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1055,'生成查询',115,1,'#','','',1,0,'F','0','0','tool:gen:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1056,'生成修改',115,2,'#','','',1,0,'F','0','0','tool:gen:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1057,'生成删除',115,3,'#','','',1,0,'F','0','0','tool:gen:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1058,'导入代码',115,2,'#','','',1,0,'F','0','0','tool:gen:import','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1059,'预览代码',115,4,'#','','',1,0,'F','0','0','tool:gen:preview','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1060,'生成代码',115,5,'#','','',1,0,'F','0','0','tool:gen:code','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1061,'客户端管理查询',123,1,'#','','',1,0,'F','0','0','system:client:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1062,'客户端管理新增',123,2,'#','','',1,0,'F','0','0','system:client:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1063,'客户端管理修改',123,3,'#','','',1,0,'F','0','0','system:client:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1064,'客户端管理删除',123,4,'#','','',1,0,'F','0','0','system:client:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1065,'客户端管理导出',123,5,'#','','',1,0,'F','0','0','system:client:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1501,'测试单表查询',1500,1,'#','','',1,0,'F','0','0','demo:demo:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1502,'测试单表新增',1500,2,'#','','',1,0,'F','0','0','demo:demo:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1503,'测试单表修改',1500,3,'#','','',1,0,'F','0','0','demo:demo:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1504,'测试单表删除',1500,4,'#','','',1,0,'F','0','0','demo:demo:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1505,'测试单表导出',1500,5,'#','','',1,0,'F','0','0','demo:demo:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1507,'测试树表查询',1506,1,'#','','',1,0,'F','0','0','demo:tree:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1508,'测试树表新增',1506,2,'#','','',1,0,'F','0','0','demo:tree:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1509,'测试树表修改',1506,3,'#','','',1,0,'F','0','0','demo:tree:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1510,'测试树表删除',1506,4,'#','','',1,0,'F','0','0','demo:tree:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1511,'测试树表导出',1506,5,'#','','',1,0,'F','0','0','demo:tree:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1600,'文件查询',118,1,'#','','',1,0,'F','0','0','system:oss:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1601,'文件上传',118,2,'#','','',1,0,'F','0','0','system:oss:upload','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1602,'文件下载',118,3,'#','','',1,0,'F','0','0','system:oss:download','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1603,'文件删除',118,4,'#','','',1,0,'F','0','0','system:oss:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1606,'企业查询',121,1,'#','','',1,0,'F','0','0','system:tenant:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1607,'企业新增',121,2,'#','','',1,0,'F','0','0','system:tenant:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1608,'企业修改',121,3,'#','','',1,0,'F','0','0','system:tenant:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1609,'企业删除',121,4,'#','','',1,0,'F','0','0','system:tenant:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1610,'企业导出',121,5,'#','','',1,0,'F','0','0','system:tenant:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1611,'企业套餐查询',122,1,'#','','',1,0,'F','0','0','system:tenantPackage:query','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1612,'企业套餐新增',122,2,'#','','',1,0,'F','0','0','system:tenantPackage:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1613,'企业套餐修改',122,3,'#','','',1,0,'F','0','0','system:tenantPackage:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1614,'企业套餐删除',122,4,'#','','',1,0,'F','0','0','system:tenantPackage:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1615,'企业套餐导出',122,5,'#','','',1,0,'F','0','0','system:tenantPackage:export','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1620,'配置列表',118,5,'#','','',1,0,'F','0','0','system:ossConfig:list','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1621,'配置添加',118,6,'#','','',1,0,'F','0','0','system:ossConfig:add','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1622,'配置编辑',118,6,'#','','',1,0,'F','0','0','system:ossConfig:edit','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(1623,'配置删除',118,6,'#','','',1,0,'F','0','0','system:ossConfig:remove','#',103,1,'2026-12-31 20:22:27',NULL,NULL,''),(9000,'企业业务',0,2,'fawrs',NULL,NULL,1,0,'M','0','0','','shopping',NULL,1,'2026-12-31 20:22:29',NULL,NULL,'FA-WSRS 企业业务域'),(9001,'业务工作台',9000,1,'workbench','fawrs/workbench/index',NULL,1,0,'C','0','0','fawrs:workbench:list','dashboard',NULL,1,'2026-12-31 20:22:29',NULL,NULL,''),(9002,'商家管理',9000,2,'merchant','fawrs/merchant/index',NULL,1,0,'C','0','0','fawrs:merchant:list','peoples',NULL,1,'2026-12-31 20:22:29',NULL,NULL,''),(9003,'门店管理',9000,3,'store','fawrs/store/index',NULL,1,0,'C','0','0','fawrs:store:list','tree',NULL,1,'2026-12-31 20:22:29',NULL,NULL,''),(9004,'商品管理',9000,4,'product','fawrs/product/index',NULL,1,0,'C','0','0','fawrs:product:list','goods',NULL,1,'2026-12-31 20:22:29',NULL,NULL,''),(9005,'销售查询',9000,5,'sale','fawrs/sale/index',NULL,1,0,'C','0','0','fawrs:sale:list','form',NULL,1,'2026-12-31 20:22:29',NULL,NULL,''),(9006,'售后中心',9000,6,'aftersale','fawrs/aftersale/index',NULL,1,0,'C','0','0','fawrs:afterSale:list','refresh_left',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'退货、具体溯源码、奖励与佣金冲正（佣金在后续阶段开放）'),(9007,'销售大屏',9000,7,'screen','fawrs/screen/index',NULL,1,0,'C','0','0','fawrs:screen:stats','monitor',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9008,'销售报表',9000,8,'report','fawrs/report/index',NULL,1,0,'C','0','0','fawrs:report:list','chart',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9009,'计费充值',9000,9,'billing','fawrs/billing/index',NULL,1,0,'C','0','0','fawrs:billing:list','money',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9010,'ERP对接',9000,10,'erp','fawrs/erp/index',NULL,1,0,'C','0','0','fawrs:erp:config','guide',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'配置→测试→启用 三步引导'),(9011,'通知中心',9000,11,'notify','fawrs/notify/index',NULL,1,0,'C','0','0','fawrs:notify:list','bell',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'我的消息、发送记录、接收人、机器人与小程序模板'),(9012,'子账号管理',9000,12,'subuser','fawrs/subuser/index',NULL,1,0,'C','0','0','fawrs:subuser:list','peoples',NULL,1,'2026-12-31 20:22:31',NULL,NULL,'企业子账号与数据范围管理'),(9013,'活码营销',9000,13,'qrcode','fawrs/qrcode/index',NULL,1,0,'C','0','0','fawrs:qrcode:list','code',NULL,1,'2026-12-31 20:22:31',NULL,NULL,'一物一码活码：活动/批次/导入生成/QR下载/码值导出'),(9014,'企微凭证',9000,14,'wework-config','fawrs/wework/config',NULL,1,0,'C','0','0','fawrs:wework:config','wechat',NULL,1,'2026-12-31 20:22:32',NULL,NULL,'租户级微信凭证：企微 corpid/secret+企业支付商户号+联系我活码（AES 存储，留空=Mock 降级）'),(9015,'风险中心',9000,15,'risk','fawrs/risk/index',NULL,1,0,'C','0','0','fawrs:risk:list','warning',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'异常退货预警、解冻与审计'),(9016,'佣金中心',9000,16,'commission','fawrs/commission/index',NULL,1,0,'C','0','0','fawrs:commission:list','money',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'店员佣金、追回与付款'),(9017,'仓储管理',9000,17,'warehouse','fawrs/warehouse/index',NULL,1,0,'C','0','0','fawrs:warehouse:list','house',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'企业仓库与扫码作业权限'),(9018,'商城履约',9000,18,'mall-order','fawrs/mall/index',NULL,1,0,'C','0','0','fawrs:mallOrder:list','shopping',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'商城订单匹配、拣货与分批履约'),(9019,'SKU销量分析',9000,19,'sku-sales','fawrs/report/sku',NULL,1,0,'C','0','0','fawrs:report:sku','chart',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'货号颜色尺码销量、退货和净销量矩阵'),(9100,'平台运营',0,90,'platform',NULL,NULL,1,0,'M','0','0','','peoples',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'FA-WSRS 总后台'),(9101,'用量与充值',9100,1,'tenant-billing','fawrs/platform/tenantBilling',NULL,1,0,'C','0','0','fawrs:platform:tenantBilling','money',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'开户联动/计费参数/手动充值'),(9102,'按件充值档位',9100,2,'package','fawrs/platform/pricing/index',NULL,1,0,'C','1','0','fawrs:platform:package','card',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9103,'支付订单',9100,3,'pay-order','fawrs/platform/payOrder',NULL,1,0,'C','0','0','fawrs:platform:payOrder','order',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9104,'计费流水',9100,4,'flow','fawrs/platform/flow',NULL,1,0,'C','0','0','fawrs:platform:flow','list',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9105,'运营报表',9100,5,'ops','fawrs/platform/ops',NULL,1,0,'C','0','0','fawrs:platform:ops','chart',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9106,'平台配置中心',9100,6,'config','fawrs/platform/config',NULL,1,0,'C','0','0','fawrs:platform:config','edit',NULL,1,'2026-12-31 20:22:30',NULL,NULL,''),(9108,'通知管理',9100,8,'notify','fawrs/platform/notify',NULL,1,0,'C','0','0','fawrs:platform:notify','message',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'发送记录/失败重发/接收人配置'),(9109,'平台子账号',9100,9,'platformSubuser','fawrs/platform/subuser',NULL,1,0,'C','0','0','fawrs:platform:subuser','peoples',NULL,1,'2026-12-31 20:22:31',NULL,NULL,'平台子账号与代理商管理（企业数据范围+开户配额）'),(9110,'小程序代发',9100,10,'wechatopen','fawrs/platform/wechatopen',NULL,1,0,'C','0','0','fawrs:platform:wechatopen','platform',NULL,1,'2026-12-31 20:22:30',NULL,NULL,'品牌配置/授权托管/代发布流水线'),(9111,'进入企业',9101,11,'',NULL,NULL,1,0,'F','0','0','fawrs:platform:impersonate','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'以目标企业管理员身份短期代操作'),(9112,'演示数据重置',9101,12,'',NULL,NULL,1,0,'F','0','0','fawrs:platform:demoReset','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'重置 990424 演示业务数据'),(9113,'服务价格',9100,7,'service-plan','fawrs/platform/pricing/index',NULL,1,0,'C','1','0','fawrs:platform:servicePlan','money',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'包年包月开通与续费价格'),(9114,'企业续费',9101,13,'',NULL,NULL,1,0,'F','0','0','fawrs:platform:tenantRenew','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'线下开通、续期和查看续费记录'),(9115,'收费项目',9100,2,'pricing','fawrs/platform/pricing/index',NULL,1,0,'C','0','0','fawrs:platform:pricing','money',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'FA-WSRS unified billing pricing entry'),(900501,'商城补报',9005,1,'',NULL,NULL,1,0,'F','0','0','fawrs:mallSale:import','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'Excel 补报第三方商城销售'),(900601,'售后导出',9006,1,'',NULL,NULL,1,0,'F','0','0','fawrs:afterSale:export','#',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'导出退货码级售后明细'),(900602,'售后处理',9006,2,'',NULL,NULL,1,0,'F','0','0','fawrs:afterSale:handle','#',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'历史异常码重新激活等处理'),(901101,'通知发送',9011,1,'',NULL,NULL,1,0,'F','0','0','fawrs:notify:send','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'手动发送站内及外部通道通知'),(901102,'通知配置',9011,2,'',NULL,NULL,1,0,'F','0','0','fawrs:notify:config','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'维护接收人、群机器人和小程序模板'),(901301,'溯源码生成',9013,1,'',NULL,NULL,1,0,'F','0','0','fawrs:qrcode:edit','#',NULL,1,'2026-12-31 20:22:33',NULL,NULL,'按 SKU 生成全局唯一溯源码'),(901302,'活码记录导出',9013,2,'',NULL,NULL,1,0,'F','0','0','fawrs:qrcode:export','#',NULL,1,'2026-12-31 20:22:33',NULL,NULL,'溯源码、扫码和领取发放记录导出'),(901303,'顾客完整身份',9013,3,'',NULL,NULL,1,0,'F','0','0','fawrs:qrcode:identity','#',NULL,1,'2026-12-31 20:22:34',NULL,NULL,'查看完整企微external_userid；默认列表和导出仍脱敏'),(901304,'领奖归属改派',9013,4,'',NULL,NULL,1,0,'F','0','0','fawrs:qrcode:claimOwner:edit','#',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'支付单创建前补录或改派领奖归属员工'),(901501,'风险处理',9015,1,'',NULL,NULL,1,0,'F','0','0','fawrs:risk:handle','#',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'解除预警和生成手机处理链接'),(901502,'风险规则配置',9015,2,'',NULL,NULL,1,0,'F','0','0','fawrs:risk:config','#',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'配置阈值、动作和通知升级'),(901503,'风险负责人管理',9015,3,'',NULL,NULL,1,0,'F','0','0','fawrs:risk:recipient','#',NULL,1,'2026-12-31 20:22:35',NULL,NULL,'维护企微、公众号和短信负责人'),(901601,'佣金台账查询',9016,1,'',NULL,NULL,1,0,'F','0','0','fawrs:commission:list','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'查询佣金、追回和付款记录'),(901602,'佣金配置',9016,2,'',NULL,NULL,1,0,'F','0','0','fawrs:commission:config','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'配置比例、账期、通道和转账场景'),(901603,'佣金付款与追回',9016,3,'',NULL,NULL,1,0,'F','0','0','fawrs:commission:payout','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'发起付款、登记线下付款和追回'),(901604,'佣金导出',9016,4,'',NULL,NULL,1,0,'F','0','0','fawrs:commission:export','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'导出佣金台账'),(901701,'新建仓库',9017,1,'',NULL,NULL,1,0,'F','0','0','fawrs:warehouse:add','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'新建企业仓库'),(901702,'编辑仓库',9017,2,'',NULL,NULL,1,0,'F','0','0','fawrs:warehouse:edit','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'编辑、启停企业仓库'),(901703,'手机发货扫码',9017,3,'',NULL,NULL,1,0,'F','0','0','fawrs:warehouse:ship','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'仓库小程序/H5扫码发货'),(901704,'手机退货收货',9017,4,'',NULL,NULL,1,0,'F','0','0','fawrs:warehouse:return','#',NULL,1,'2026-12-31 20:22:36',NULL,NULL,'仓库小程序/H5扫码退货'),(901801,'订单导入',9018,1,'',NULL,NULL,1,0,'F','0','0','fawrs:mallOrder:import','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'导入商城订单和重处理跳过行'),(901802,'调整未发数量',9018,2,'',NULL,NULL,1,0,'F','0','0','fawrs:mallOrder:adjust','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'调整未发货订单数量'),(901803,'取消或关闭',9018,3,'',NULL,NULL,1,0,'F','0','0','fawrs:mallOrder:cancel','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'取消未发货订单或关闭未发余量'),(901804,'异常发货授权',9018,4,'',NULL,NULL,1,0,'F','0','0','fawrs:warehouse:shipOverride','#',NULL,1,'2026-12-31 20:22:37',NULL,NULL,'填写原因后允许错SKU或超量发货');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_notice` (
  `notice_id` bigint(20) NOT NULL COMMENT '公告ID',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `notice_title` varchar(50) NOT NULL COMMENT '公告标题',
  `notice_type` char(1) NOT NULL COMMENT '公告类型（1通知 2公告）',
  `notice_content` longblob COMMENT '公告内容',
  `status` char(1) DEFAULT '0' COMMENT '公告状态（0正常 1关闭）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(255) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`notice_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知公告表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_oper_log` (
  `oper_id` bigint(20) NOT NULL COMMENT '日志主键',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `title` varchar(50) DEFAULT '' COMMENT '模块标题',
  `business_type` int(2) DEFAULT '0' COMMENT '业务类型（0其它 1新增 2修改 3删除）',
  `method` varchar(100) DEFAULT '' COMMENT '方法名称',
  `request_method` varchar(10) DEFAULT '' COMMENT '请求方式',
  `operator_type` int(1) DEFAULT '0' COMMENT '操作类别（0其它 1后台用户 2手机端用户）',
  `oper_name` varchar(50) DEFAULT '' COMMENT '操作人员',
  `dept_name` varchar(50) DEFAULT '' COMMENT '部门名称',
  `oper_url` varchar(255) DEFAULT '' COMMENT '请求URL',
  `oper_ip` varchar(128) DEFAULT '' COMMENT '主机地址',
  `oper_location` varchar(255) DEFAULT '' COMMENT '操作地点',
  `oper_param` varchar(4000) DEFAULT '' COMMENT '请求参数',
  `json_result` varchar(4000) DEFAULT '' COMMENT '返回参数',
  `status` int(1) DEFAULT '0' COMMENT '操作状态（0正常 1异常）',
  `error_msg` varchar(4000) DEFAULT '' COMMENT '错误消息',
  `oper_time` datetime DEFAULT NULL COMMENT '操作时间',
  `cost_time` bigint(20) DEFAULT '0' COMMENT '消耗时间',
  PRIMARY KEY (`oper_id`),
  KEY `idx_sys_oper_log_bt` (`business_type`),
  KEY `idx_sys_oper_log_s` (`status`),
  KEY `idx_sys_oper_log_ot` (`oper_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_oss` (
  `oss_id` bigint(20) NOT NULL COMMENT '对象存储主键',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `file_name` varchar(255) NOT NULL DEFAULT '' COMMENT '文件名',
  `original_name` varchar(255) NOT NULL DEFAULT '' COMMENT '原名',
  `file_suffix` varchar(10) NOT NULL DEFAULT '' COMMENT '文件后缀名',
  `url` varchar(500) NOT NULL COMMENT 'URL地址',
  `ext1` text COMMENT '扩展字段',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `create_by` bigint(20) DEFAULT NULL COMMENT '上传人',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新人',
  `service` varchar(20) NOT NULL DEFAULT 'minio' COMMENT '服务商',
  PRIMARY KEY (`oss_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='OSS对象存储表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_oss_config` (
  `oss_config_id` bigint(20) NOT NULL COMMENT '主键',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `config_key` varchar(20) NOT NULL DEFAULT '' COMMENT '配置key',
  `access_key` varchar(255) DEFAULT '' COMMENT 'accessKey',
  `secret_key` varchar(255) DEFAULT '' COMMENT '秘钥',
  `bucket_name` varchar(255) DEFAULT '' COMMENT '桶名称',
  `prefix` varchar(255) DEFAULT '' COMMENT '前缀',
  `endpoint` varchar(255) DEFAULT '' COMMENT '访问站点',
  `domain` varchar(255) DEFAULT '' COMMENT '自定义域名',
  `is_https` char(1) DEFAULT 'N' COMMENT '是否https（Y=是,N=否）',
  `region` varchar(255) DEFAULT '' COMMENT '域',
  `access_policy` char(1) NOT NULL DEFAULT '1' COMMENT '桶权限类型(0=private 1=public 2=custom)',
  `status` char(1) DEFAULT '1' COMMENT '是否默认（0=是,1=否）',
  `ext1` varchar(255) DEFAULT '' COMMENT '扩展字段',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`oss_config_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='对象存储配置表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_oss_config` VALUES (1,'000000','minio','ruoyi','ruoyi123','ruoyi','','127.0.0.1:9000','','N','','1','0','',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29',NULL),(2,'000000','qiniu','XXXXXXXXXXXXXXX','XXXXXXXXXXXXXXX','ruoyi','','s3-cn-north-1.qiniucs.com','','N','','1','1','',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29',NULL),(3,'000000','aliyun','XXXXXXXXXXXXXXX','XXXXXXXXXXXXXXX','ruoyi','','oss-cn-beijing.aliyuncs.com','','N','','1','1','',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29',NULL),(4,'000000','qcloud','XXXXXXXXXXXXXXX','XXXXXXXXXXXXXXX','ruoyi-1240000000','','cos.ap-beijing.myqcloud.com','','N','ap-beijing','1','1','',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29',NULL),(5,'000000','image','ruoyi','ruoyi123','ruoyi','image','127.0.0.1:9000','','N','','1','1','',103,1,'2026-12-31 20:22:29',1,'2026-12-31 20:22:29',NULL);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_post` (
  `post_id` bigint(20) NOT NULL COMMENT '岗位ID',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `dept_id` bigint(20) NOT NULL COMMENT '部门id',
  `post_code` varchar(64) NOT NULL COMMENT '岗位编码',
  `post_category` varchar(100) DEFAULT NULL COMMENT '岗位类别编码',
  `post_name` varchar(50) NOT NULL COMMENT '岗位名称',
  `post_sort` int(4) NOT NULL COMMENT '显示顺序',
  `status` char(1) NOT NULL COMMENT '状态（0正常 1停用）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='岗位信息表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_role` (
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `role_name` varchar(30) NOT NULL COMMENT '角色名称',
  `role_key` varchar(100) NOT NULL COMMENT '角色权限字符串',
  `role_sort` int(4) NOT NULL COMMENT '显示顺序',
  `data_scope` char(1) DEFAULT '1' COMMENT '数据范围（1：全部数据权限 2：自定数据权限 3：本部门数据权限 4：本部门及以下数据权限 5：仅本人数据权限 6：部门及以下或本人数据权限）',
  `menu_check_strictly` tinyint(1) DEFAULT '1' COMMENT '菜单树选择项是否关联显示',
  `dept_check_strictly` tinyint(1) DEFAULT '1' COMMENT '部门树选择项是否关联显示',
  `status` char(1) NOT NULL COMMENT '角色状态（0正常 1停用）',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色信息表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_role` VALUES (1,'000000','超级管理员','superadmin',1,'1',1,1,'0','0',103,1,'2026-12-31 20:22:27',NULL,NULL,'超级管理员');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_role_dept` (
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  `dept_id` bigint(20) NOT NULL COMMENT '部门ID',
  PRIMARY KEY (`role_id`,`dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色和部门关联表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_role_menu` (
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  `menu_id` bigint(20) NOT NULL COMMENT '菜单ID',
  PRIMARY KEY (`role_id`,`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色和菜单关联表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_social` (
  `id` bigint(20) NOT NULL COMMENT '主键',
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户id',
  `auth_id` varchar(255) NOT NULL COMMENT '平台+平台唯一id',
  `source` varchar(255) NOT NULL COMMENT '用户来源',
  `open_id` varchar(255) DEFAULT NULL COMMENT '平台编号唯一id',
  `user_name` varchar(30) NOT NULL COMMENT '登录账号',
  `nick_name` varchar(30) DEFAULT '' COMMENT '用户昵称',
  `email` varchar(255) DEFAULT '' COMMENT '用户邮箱',
  `avatar` varchar(500) DEFAULT '' COMMENT '头像地址',
  `access_token` varchar(2000) NOT NULL COMMENT '用户的授权令牌',
  `expire_in` int(11) DEFAULT NULL COMMENT '用户的授权令牌的有效期，部分平台可能没有',
  `refresh_token` varchar(255) DEFAULT NULL COMMENT '刷新令牌，部分平台可能没有',
  `access_code` varchar(2000) DEFAULT NULL COMMENT '平台的授权信息，部分平台可能没有',
  `union_id` varchar(255) DEFAULT NULL COMMENT '用户的 unionid',
  `scope` varchar(255) DEFAULT NULL COMMENT '授予的权限，部分平台可能没有',
  `token_type` varchar(255) DEFAULT NULL COMMENT '个别平台的授权信息，部分平台可能没有',
  `id_token` varchar(2000) DEFAULT NULL COMMENT 'id token，部分平台可能没有',
  `mac_algorithm` varchar(255) DEFAULT NULL COMMENT '小米平台用户的附带属性，部分平台可能没有',
  `mac_key` varchar(255) DEFAULT NULL COMMENT '小米平台用户的附带属性，部分平台可能没有',
  `code` varchar(255) DEFAULT NULL COMMENT '用户的授权code，部分平台可能没有',
  `oauth_token` varchar(255) DEFAULT NULL COMMENT 'Twitter平台用户的附带属性，部分平台可能没有',
  `oauth_token_secret` varchar(255) DEFAULT NULL COMMENT 'Twitter平台用户的附带属性，部分平台可能没有',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='社会化关系表';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_tenant` (
  `id` bigint(20) NOT NULL COMMENT 'id',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户编号',
  `contact_user_name` varchar(20) DEFAULT NULL COMMENT '联系人',
  `contact_phone` varchar(20) DEFAULT NULL COMMENT '联系电话',
  `company_name` varchar(30) DEFAULT NULL COMMENT '企业名称',
  `license_number` varchar(30) DEFAULT NULL COMMENT '统一社会信用代码',
  `address` varchar(200) DEFAULT NULL COMMENT '地址',
  `intro` varchar(200) DEFAULT NULL COMMENT '企业简介',
  `domain` varchar(200) DEFAULT NULL COMMENT '域名',
  `mall_mch_id` varchar(32) DEFAULT NULL COMMENT '平台绑定的商城主体/商户ID（平台维护）',
  `remark` varchar(200) DEFAULT NULL COMMENT '备注',
  `package_id` bigint(20) DEFAULT NULL COMMENT '租户套餐编号',
  `expire_time` datetime DEFAULT NULL COMMENT '过期时间',
  `account_count` int(11) DEFAULT '-1' COMMENT '用户数量（-1不限制）',
  `status` char(1) DEFAULT '0' COMMENT '租户状态（0正常 1停用）',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_tenant` VALUES (1,'000000','管理员','','平台公司',NULL,NULL,'平台管理租户',NULL,NULL,NULL,NULL,NULL,-1,'0','0',103,1,'2026-12-31 20:22:27',NULL,NULL);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_tenant_package` (
  `package_id` bigint(20) NOT NULL COMMENT '租户套餐id',
  `package_name` varchar(20) DEFAULT NULL COMMENT '套餐名称',
  `menu_ids` varchar(3000) DEFAULT NULL COMMENT '关联菜单id',
  `remark` varchar(200) DEFAULT NULL COMMENT '备注',
  `menu_check_strictly` tinyint(1) DEFAULT '1' COMMENT '菜单树选择项是否关联显示',
  `status` char(1) DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`package_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户套餐表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_tenant_package` VALUES (900001,'企业标准套餐','1,101,1008,1009,1010,1011,1012,9000,9001,9002,9003,9004,9005,9006,9007,9008,9009,9010,9011,9012,9013,9014,1013,901301,901302,901303,901304,900601,900602,9015,901501,901502,901503,9016,901601,901602,901603,901604,900501,9017,901701,901702,901703,901704,9018,901801,901802,901803,901804,9019,901101,901102','FA-WSRS 企业租户默认套餐',1,'0','0',NULL,1,'2026-12-31 20:22:29',NULL,NULL);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_user` (
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `tenant_id` varchar(20) DEFAULT '000000' COMMENT '租户编号',
  `dept_id` bigint(20) DEFAULT NULL COMMENT '部门ID',
  `user_name` varchar(30) NOT NULL COMMENT '用户账号',
  `nick_name` varchar(30) NOT NULL COMMENT '用户昵称',
  `user_type` varchar(10) DEFAULT 'sys_user' COMMENT '用户类型（sys_user系统用户）',
  `email` varchar(50) DEFAULT '' COMMENT '用户邮箱',
  `phonenumber` varchar(11) DEFAULT '' COMMENT '手机号码',
  `sex` char(1) DEFAULT '0' COMMENT '用户性别（0男 1女 2未知）',
  `avatar` bigint(20) DEFAULT NULL COMMENT '头像地址',
  `password` varchar(100) DEFAULT '' COMMENT '密码',
  `status` char(1) DEFAULT '0' COMMENT '账号状态（0正常 1停用）',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志（0代表存在 1代表删除）',
  `login_ip` varchar(128) DEFAULT '' COMMENT '最后登录IP',
  `login_date` datetime DEFAULT NULL COMMENT '最后登录时间',
  `create_dept` bigint(20) DEFAULT NULL COMMENT '创建部门',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint(20) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户信息表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_user` VALUES (1,'000000',100,'admin','系统管理员','sys_user','','15888888888','1',NULL,'$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2','0','0','127.0.0.1','2026-12-31 20:22:27',103,1,'2026-12-31 20:22:27',NULL,NULL,'管理员');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_user_post` (
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `post_id` bigint(20) NOT NULL COMMENT '岗位ID',
  PRIMARY KEY (`user_id`,`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户与岗位关联表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_user_post` VALUES (1,1);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `sys_user_role` (
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  PRIMARY KEY (`user_id`,`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户和角色关联表';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `sys_user_role` VALUES (1,1);
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_account` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `balance` int(11) NOT NULL DEFAULT '0' COMMENT '件数余额',
  `version` int(11) NOT NULL DEFAULT '0' COMMENT '乐观锁版本号',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_account_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户计费账户';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_billing_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `price_per_item` decimal(10,4) NOT NULL DEFAULT '0.0500' COMMENT '单价(元/件，展示用)',
  `overdraft_limit` int(11) NOT NULL DEFAULT '0' COMMENT '欠费额度(件)',
  `block_on_overdraft` char(1) NOT NULL DEFAULT '0' COMMENT '欠费拦截开关(0只提醒不中断)',
  `alert_threshold` int(11) NOT NULL DEFAULT '100' COMMENT '余额提醒阈值(件)',
  `billing_mode` varchar(16) NOT NULL DEFAULT 'ITEM' COMMENT 'ITEM按件/PERIOD包年包月/NONE不计费',
  `trial_used` char(1) NOT NULL DEFAULT '0' COMMENT '是否已使用自动试用',
  `trial_start_time` datetime DEFAULT NULL COMMENT '试用开始时间',
  `trial_end_time` datetime DEFAULT NULL COMMENT '试用结束时间',
  `disabled_reason` varchar(16) DEFAULT NULL COMMENT 'EXPIRED到期停用/MANUAL人工停用',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tbc_tenant` (`tenant_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COMMENT='租户计费参数';
/*!40101 SET character_set_client = @saved_cs_client */;
INSERT INTO `tenant_billing_config` VALUES (1,'000000',0.0500,0,'0',100,'NONE','1',NULL,NULL,NULL,'2026-12-31 20:22:37','2026-12-31 20:22:37');
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_brand` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `brand_name` varchar(64) NOT NULL COMMENT '品牌名称',
  `logo` varchar(255) DEFAULT NULL COMMENT '品牌Logo URL',
  `theme_color` varchar(16) DEFAULT '#409EFF' COMMENT '主题色',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_brand_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户品牌配置';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_erp_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `erp_type` varchar(20) NOT NULL DEFAULT 'http' COMMENT '适配器类型(demo进程内演示/http通用HTTP JSON)',
  `base_url` varchar(255) DEFAULT '' COMMENT 'ERP 服务地址(http类型)',
  `app_key` varchar(64) DEFAULT '' COMMENT 'AppKey',
  `app_secret_enc` varchar(512) DEFAULT '' COMMENT 'AppSecret(AES加密)',
  `status` char(1) DEFAULT '1' COMMENT '启用状态(0启用 1停用)',
  `last_test_time` datetime DEFAULT NULL COMMENT '最近测试时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_erp_config_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户ERP对接配置';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_notify` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `notify_openid` varchar(128) DEFAULT NULL COMMENT '公众号接收openid',
  `notify_phone` varchar(20) DEFAULT NULL COMMENT '短信接收手机号',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notify_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户通知接收人';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_renewal_record` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `change_type` varchar(20) NOT NULL COMMENT 'TRIAL/OFFLINE/WECHAT/ADMIN_ADJUST',
  `plan_id` bigint(20) DEFAULT NULL,
  `order_no` varchar(64) DEFAULT NULL,
  `months` int(11) NOT NULL DEFAULT '0',
  `previous_expire_time` datetime DEFAULT NULL,
  `new_expire_time` datetime DEFAULT NULL,
  `amount_fen` int(11) NOT NULL DEFAULT '0',
  `pay_channel` varchar(20) DEFAULT NULL COMMENT 'WECHAT/OFFLINE_BANK/OFFLINE_WECHAT等',
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_trr_order_no` (`order_no`),
  KEY `idx_trr_tenant_time` (`tenant_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业服务开通与续费记录';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_service_plan` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `name` varchar(64) NOT NULL COMMENT '套餐名称，如包月/包年',
  `months` int(11) NOT NULL COMMENT '服务月数',
  `price` decimal(10,2) NOT NULL COMMENT '售价（元）',
  `sort` int(11) NOT NULL DEFAULT '0',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0上架 1下架',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tsp_status_sort` (`status`,`sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业服务续费价格';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `tenant_wework_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主企业）',
  `provider` varchar(20) NOT NULL DEFAULT 'mock' COMMENT 'mock/wework/wx_transfer',
  `transfer_mode` varchar(20) DEFAULT NULL COMMENT '新版转账模式 confirm/auto',
  `corp_id` varchar(64) DEFAULT NULL COMMENT '企业微信 corpid',
  `open_platform_appid` varchar(64) DEFAULT NULL COMMENT '顾客unionid所属微信开放平台应用AppID',
  `corp_secret_enc` varchar(500) DEFAULT NULL COMMENT '企微应用 secret（AES 加密存储）',
  `agent_id` varchar(32) DEFAULT NULL COMMENT '企微自建应用 agentid（OAuth 换 external_userid/消息发送）',
  `pay_agent_id` varchar(64) DEFAULT NULL COMMENT '企微支付应用agentid',
  `pay_secret_enc` varchar(500) DEFAULT NULL COMMENT '企微支付应用secret（AES）',
  `mch_id` varchar(32) DEFAULT NULL COMMENT '企业支付商户号（企微绑定的微信支付商户号）',
  `transfer_appid` varchar(64) DEFAULT NULL COMMENT '收款openid所属AppID',
  `transfer_scene_id` varchar(64) DEFAULT NULL COMMENT '微信转账场景ID',
  `transfer_scene_report` text COMMENT '转账场景报备信息JSON',
  `api_v3_key_enc` varchar(500) DEFAULT NULL COMMENT '微信支付 APIv3 密钥（AES 加密存储）',
  `merchant_private_key_enc` text COMMENT '商户API私钥（AES加密）',
  `merchant_cert_serial` varchar(128) DEFAULT NULL COMMENT '商户证书序列号',
  `wechatpay_public_key_id` varchar(128) DEFAULT NULL COMMENT '微信支付公钥ID',
  `wechatpay_public_key_enc` text COMMENT '微信支付公钥（AES加密）',
  `transfer_single_max_fen` int(11) NOT NULL DEFAULT '20000' COMMENT '本商户单笔转账上限（分）',
  `api_v2_key_enc` varchar(500) DEFAULT NULL COMMENT '微信支付APIv2密钥（AES）',
  `pay_cert_enc` mediumblob COMMENT '商户PKCS12证书（AES加密）',
  `pay_cert_password_enc` varchar(500) DEFAULT NULL COMMENT '商户证书密码（AES）',
  `contact_config_id` varchar(64) DEFAULT NULL COMMENT '企微「联系我」活码 config_id',
  `contact_qr_url` varchar(255) DEFAULT NULL COMMENT '「联系我」二维码图片URL（落地页展示）',
  `contact_userids` varchar(500) DEFAULT NULL COMMENT '临时联系我接待成员userid，逗号分隔',
  `callback_token` varchar(64) DEFAULT NULL COMMENT '企微回调 Token（「联系我」回调配置）',
  `callback_aes_key_enc` varchar(500) DEFAULT NULL COMMENT '企微回调 EncodingAESKey（43 位，AES 加密存储）',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_twc_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户级微信凭证（活码领奖链路）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `user_merchant_scope` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `user_id` bigint(20) NOT NULL COMMENT '子账号用户id(sys_user)',
  `merchant_id` bigint(20) NOT NULL COMMENT '授权商家id',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ums_user_merchant` (`user_id`,`merchant_id`),
  KEY `idx_ums_tenant` (`tenant_id`),
  KEY `idx_ums_merchant` (`merchant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='子账号-商家数据范围授权';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `user_store_scope` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `user_id` bigint(20) NOT NULL COMMENT '子账号用户id(sys_user)',
  `store_id` bigint(20) NOT NULL COMMENT '授权门店id',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_uss_user_store` (`user_id`,`store_id`),
  KEY `idx_uss_tenant` (`tenant_id`),
  KEY `idx_uss_store` (`store_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='子账号-门店数据范围授权';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `user_tenant_scope` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id（行属主=平台 000000）',
  `user_id` bigint(20) NOT NULL COMMENT '平台子账号用户id(sys_user)',
  `scoped_tenant_id` varchar(20) NOT NULL COMMENT '授权管理的企业租户id',
  `create_by` bigint(20) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_uts_user_tenant` (`user_id`,`scoped_tenant_id`),
  KEY `idx_uts_scoped` (`scoped_tenant_id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COMMENT='平台子账号-企业数据范围授权';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `warehouse_order_exception` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `order_id` bigint(20) NOT NULL,
  `shipment_id` bigint(20) NOT NULL,
  `code_id` bigint(20) DEFAULT NULL,
  `exception_type` varchar(32) NOT NULL,
  `expected_sku_id` bigint(20) DEFAULT NULL,
  `actual_sku_id` bigint(20) DEFAULT NULL,
  `reason` varchar(500) NOT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_order_exception` (`order_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城订单异常发货审计';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `warehouse_shipment` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `shipment_no` varchar(64) NOT NULL,
  `warehouse_id` bigint(20) NOT NULL,
  `mall_order_id` bigint(20) DEFAULT NULL,
  `sale_order_id` bigint(20) DEFAULT NULL,
  `ship_type` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `operator_type` varchar(20) DEFAULT NULL,
  `operator_id` bigint(20) DEFAULT NULL,
  `operator_name` varchar(64) DEFAULT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'CONFIRMED',
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `confirm_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shipment_request` (`tenant_id`,`request_id`),
  KEY `idx_shipment_order` (`mall_order_id`),
  KEY `idx_shipment_warehouse` (`tenant_id`,`warehouse_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仓库出库单';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `warehouse_shipment_code` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `shipment_id` bigint(20) NOT NULL,
  `shipment_item_id` bigint(20) NOT NULL,
  `order_id` bigint(20) NOT NULL,
  `order_item_id` bigint(20) NOT NULL,
  `code_id` bigint(20) NOT NULL,
  `cycle_id` bigint(20) NOT NULL,
  `unique_value` varchar(64) NOT NULL,
  `exception_flag` char(1) NOT NULL DEFAULT '0',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shipment_code_cycle` (`cycle_id`),
  KEY `idx_shipment_code_shipment` (`shipment_id`),
  KEY `idx_shipment_code_value` (`unique_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='出库单与溯源码关系';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `warehouse_shipment_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `shipment_id` bigint(20) NOT NULL,
  `mall_order_item_id` bigint(20) DEFAULT NULL,
  `sku_id` bigint(20) NOT NULL,
  `barcode` varchar(64) NOT NULL,
  `product_code` varchar(64) NOT NULL,
  `product_name` varchar(128) NOT NULL,
  `color_name` varchar(64) NOT NULL,
  `size_name` varchar(64) NOT NULL,
  `qty` int(11) NOT NULL,
  `exception_qty` int(11) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_shipment_item` (`shipment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仓库出库SKU明细';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `wechat_open_authorizer` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `authorizer_appid` varchar(40) NOT NULL COMMENT '授权方小程序appid',
  `access_token` varchar(512) DEFAULT NULL COMMENT 'authorizer_access_token(AES)',
  `refresh_token` varchar(512) DEFAULT NULL COMMENT 'authorizer_refresh_token(AES)',
  `func_info` varchar(500) DEFAULT NULL COMMENT '权限集(JSON)',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '状态(0已授权 1已取消)',
  `auth_time` datetime DEFAULT NULL COMMENT '授权时间',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_authorizer_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='微信第三方平台授权方';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `wechat_open_release` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` varchar(20) NOT NULL COMMENT '租户id',
  `template_id` varchar(40) DEFAULT NULL COMMENT '模板库模板ID',
  `draft_id` varchar(40) DEFAULT NULL COMMENT '草稿ID',
  `version` varchar(20) DEFAULT NULL COMMENT '版本号(如 1.0.0)',
  `status` varchar(20) NOT NULL DEFAULT 'draft' COMMENT '状态(draft草稿/auditing审核中/rejected已驳回/released已发布)',
  `ext_json` text COMMENT '渲染后的 ext.json',
  `audit_id` varchar(40) DEFAULT NULL COMMENT '审核单ID',
  `reject_reason` varchar(255) DEFAULT NULL COMMENT '驳回原因',
  `release_time` datetime DEFAULT NULL COMMENT '发布时间',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_release_tenant` (`tenant_id`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小程序代发布流水线';
/*!40101 SET character_set_client = @saved_cs_client */;

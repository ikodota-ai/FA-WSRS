# 通知归属、场景目录与自助偏好基础实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在不重写通知投递、日志和重发能力的前提下，建立统一场景目录、接收人归属、场景级订阅、企业治理策略和商家/门店/店员自助偏好基础。

**Architecture:** 保留 `notify_receiver`、`notify_log`、企微机器人和小程序配额体系；新增 `notify_subscription` 保存“接收人 × 场景”的独立通道，新增 `notify_scene_policy` 保存企业级开关和通道限制。Admin 只维护 `TENANT` 内部接收人，门店端根据登录身份解析 `MERCHANT/STORE/SELF` 主体，所有越权判断在服务端完成。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、MySQL 5.7、Vue 3、Element Plus、uni-app、Vitest、JUnit 5/Mockito。

## Global Constraints

- 不修改已经执行的 V43、V45-V48 迁移；本次使用下一个未占用版本 `V50`。
- 不删除 `notify_receiver.scenes/channels`；保存新订阅时必须在同一事务同步旧列，供回滚版本读取。
- 自动投递以 `notify_subscription` 和 `notify_scene_policy` 为准；旧列不再是独立配置入口。
- Admin 不得新增 `MERCHANT`、`STORE`、`SALESPERSON` 固定接收人；历史数据只可由对应主体或风控解绑流程处理。
- 商家只能管理本商家及旗下门店；门店只能管理本店；店员和企业员工只能管理本人 `SELF` 偏好。
- 不信任请求中的 `tenantId`、`salespersonId`、`principalType` 或 `principalId`；租户和当前主体来自登录态。
- 未接入业务事件的场景必须 `configurable=false`，只展示“即将开放”，不能保存虚假开关。
- 新个人场景默认仅 `IN_APP`；`MP_SUBSCRIBE` 必须本人完成订阅授权，`SMS` 不向店员开放。
- 汇总时区固定 `Asia/Shanghai`；商家/门店日报默认 `21:30`，个人佣金日报默认 `22:00`。
- 销售日报金额必须标注“吊牌价口径”，不得称为实际营业收入。
- 不连接、不修改生产 RDS；不改动 `000000`、`952446` 正式业务数据。
- `PLATFORM` 本期只保留归属常量；平台全局运维告警尚未接入，不把 `000000` 的企业级计费/风控订阅冒充平台全局订阅。
- 不提交、不推送、不部署、不生成发布包，除非用户另行明确要求。
- 工作区已有大量未提交改动；禁止 `git reset --hard`、`git clean`、回滚无关文件或批量格式化。

---

## File Map

### 后端新增

- `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/notify/catalog/NotifyOwnerScope.java`：五种归属常量。
- `.../notify/catalog/NotifySceneDefinition.java`：场景元数据记录。
- `.../notify/catalog/NotifySceneCatalog.java`：后端唯一完整场景目录。
- `.../notify/domain/NotifySubscription.java`、`.../notify/domain/NotifyScenePolicy.java`：订阅和策略实体。
- `.../notify/mapper/NotifySubscriptionMapper.java`、`.../notify/mapper/NotifyScenePolicyMapper.java`：MyBatis Mapper。
- `.../notify/service/NotifyScenePolicyService.java`：企业策略读取、保存、通道裁剪和短信月度额度。
- `.../notify/service/NotifySubscriptionService.java`：场景订阅 upsert、旧列同步、投递通道解析。
- `.../notify/service/NotifySubjectService.java`：门店端登录主体和商家旗下门店归属校验。
- `.../notify/service/NotifyPreferenceService.java`：Admin/门店端偏好视图、默认值和保存编排。
- `server/script/sql/fawrs/V50__notification_ownership_preferences.sql`：归属、订阅、策略、幂等键迁移。
- `deploy/notify-v50-preflight.sql`、`deploy/notify-v50-postcheck.sql`：只读预检和后检。

### 后端修改

- `.../notify/domain/NotifyReceiver.java`、`.../risk/domain/QrcodeRiskRecipient.java`：增加 `ownerScope/ownerId`。
- `.../notify/domain/NotifyLog.java`：增加 `dedupeKey`。
- `.../notify/controller/NotifyCenterController.java`：场景目录、订阅、策略接口；内部账号目录。
- `.../notify/controller/StoreNotifyController.java`：偏好 GET/PUT。
- `.../notify/service/NotifyReceiverService.java`：仅允许企业内部接收人；保存后同步订阅。
- `.../notify/service/NotifyDeliveryService.java`：支持按场景解析出的通道集合发送；手动发送限制 `TENANT`。
- `.../notify/service/NotifySceneService.java`：从订阅和策略解析计费通知。
- `.../risk/service/RiskRecipientService.java`：风控保存后同步 `risk_alert` 订阅。
- `.../risk/service/RiskNotificationService.java`：只向 `TENANT` 固定接收人投递，并应用场景策略。
- `.../notify/service/MpSubscribeService.java`：查询某主体某场景是否有可用订阅配额。

### 前端

- `admin/src/api/fawrs/notify.ts`：目录、订阅、策略 API 和类型。
- `admin/src/views/fawrs/notify/index.vue`：接收人偏好抽屉、企业策略页签、后端场景选项。
- `admin/src/views/fawrs/notify/notifyUtils.ts`：策略校验和场景名称展示辅助函数。
- `admin/src/views/fawrs/notify/notifyUtils.test.ts`：辅助函数测试。
- `app/src/api/notify.ts`：偏好类型和 API。
- `app/src/pages/notify/settings.vue`：通知设置、商家旗下门店切换、场景开关。
- `app/src/pages/notify/preferenceUtils.ts`、`preferenceUtils.test.ts`：纯函数及 Node 测试。
- `app/src/pages.json`、`app/src/pages/my/index.vue`：通知设置入口。

---

## Task 1: 后端统一场景目录

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/notify/catalog/NotifyOwnerScope.java`
- Create: `.../notify/catalog/NotifySceneDefinition.java`
- Create: `.../notify/catalog/NotifySceneCatalog.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/notify/NotifySceneCatalogTest.java`

**Interfaces:**
- Produces: `NotifySceneDefinition(String scene, String name, String description, String ownerScope, String recipientStrategy, String dataScope, List<String> defaultChannels, List<String> allowedChannels, String frequency, int phase, boolean paidChannel, boolean configurable)`。
- Produces: `NotifySceneCatalog.all()`、`forOwner(String)`、`find(String)`、`requireConfigurable(String scene, String ownerScope)`。
- Produces: `NotifySceneDefinition.receiverChannels()`，从 `allowedChannels` 中排除 `WECOM_BOT`。

- [x] **Step 1: 写失败测试**

```java
@ExtendWith(MockitoExtension.class)
class NotifySceneCatalogTest {
    private final NotifySceneCatalog catalog = new NotifySceneCatalog();

    @Test
    void onlyWiredTenantScenesAreConfigurable() {
        assertTrue(catalog.requireConfigurable("low_balance", NotifyOwnerScope.TENANT).configurable());
        assertTrue(catalog.find("risk_alert").orElseThrow().configurable());
        assertFalse(catalog.find("sale_reported").orElseThrow().configurable());
        assertFalse(catalog.find("sales_daily_store").orElseThrow().configurable());
    }

    @Test
    void personalScenesNeverAllowSmsOrWecomBot() {
        NotifySceneDefinition sale = catalog.find("sale_reported").orElseThrow();
        assertEquals(Set.of("IN_APP", "MP_SUBSCRIBE"), new HashSet<>(sale.allowedChannels()));
        assertFalse(sale.receiverChannels().contains("WECOM_BOT"));
    }

    @Test
    void cannotSaveWrongOwnerOrPlannedScene() {
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("low_balance", NotifyOwnerScope.SELF));
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("sale_reported", NotifyOwnerScope.SELF));
        assertThrows(ServiceException.class,
            () -> catalog.requireConfigurable("not_exists", NotifyOwnerScope.TENANT));
    }
}
```

- [x] **Step 2: 运行并确认失败**

Run:

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=NotifySceneCatalogTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败，提示 `notify.catalog` 包或类不存在。

- [x] **Step 3: 最小实现目录**

`NotifyOwnerScope` 定义 `PLATFORM/TENANT/MERCHANT/STORE/SELF`。`NotifySceneCatalog` 在构造函数中创建不可变 `List<NotifySceneDefinition>`，至少包含：

| scene | owner | frequency | configurable |
|---|---|---|---|
| `low_balance` | TENANT | REALTIME | true |
| `arrears` | TENANT | REALTIME | true |
| `recharge_success` | TENANT | REALTIME | true |
| `risk_alert` | TENANT | REALTIME | true |
| `sale_reported` / `sale_returned` | SELF | REALTIME | false |
| `commission_daily` | SELF | DAILY | false |
| `commission_payout_result` | SELF | REALTIME | false |
| `sales_daily_merchant` | MERCHANT | DAILY | false |
| `sales_daily_store` | STORE | DAILY | false |
| `claim_payment_exception` / `payout_exception` / `mall_import_result` / `wechat_integration_exception` | TENANT | REALTIME | false |
| `tenant_expiring` / `tenant_expired` | TENANT | DAILY | false |
| `sales_daily_tenant` | TENANT | DAILY | false |
| `sales_weekly_merchant` / `sales_weekly_store` | MERCHANT/STORE | WEEKLY | false |
| `warehouse_task_digest` / `warehouse_exception` | SELF | DAILY/REALTIME | false |
| `qrcode_batch_result` / `prize_pool_exhausted` / `activity_daily` | TENANT | REALTIME/DAILY | false |

活动场景的 `defaultChannels` 为 `List.of("IN_APP")`，`allowedChannels` 为 `IN_APP,WECOM,WECOM_BOT,WECHAT_MP,SMS,MP_SUBSCRIBE`（按场景裁剪）。个人场景只允许 `IN_APP,MP_SUBSCRIBE`；商家和门店允许 `IN_APP,MP_SUBSCRIBE,WECHAT_MP,SMS`。所有 `paidChannel=true` 仅用于 `SMS`。

`requireConfigurable` 的错误文案分别使用“场景不存在”“该场景不属于当前配置层级”“该场景尚未接入，暂不能设置”，状态码为 400；找不到接收人时才使用 404。

- [x] **Step 4: 运行测试并确认通过**

Run the same Maven command. Expected: `NotifySceneCatalogTest` 3 个测试通过。

---

## Task 2: V50 归属、订阅、策略和幂等键迁移

**Files:**
- Create: `server/script/sql/fawrs/V50__notification_ownership_preferences.sql`
- Create: `deploy/notify-v50-preflight.sql`
- Create: `deploy/notify-v50-postcheck.sql`

**Interfaces:**
- Produces: `notify_receiver.owner_scope/owner_id`。
- Produces: `notify_subscription` 唯一键 `uk_notify_subscription_scene(receiver_id, scene)`。
- Produces: `notify_scene_policy` 唯一键 `uk_notify_policy_scene(tenant_id, scene)`。
- Produces: `notify_log.dedupe_key` 和唯一键 `uk_notify_dedupe(tenant_id, dedupe_key)`。

- [x] **Step 1: 写只读 preflight**

`deploy/notify-v50-preflight.sql` 必须包含以下检查，并在文件头注明“执行前逐项确认；预期 V50 对象均不存在”：

```sql
SELECT DATABASE() AS current_database, VERSION() AS mysql_version, NOW() AS checked_at;

SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND ((table_name = 'notify_receiver' AND column_name IN ('owner_scope', 'owner_id'))
    OR (table_name = 'notify_log' AND column_name = 'dedupe_key'))
ORDER BY table_name, column_name;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('notify_subscription', 'notify_scene_policy')
ORDER BY table_name;

SELECT principal_type, COUNT(*) AS receiver_count
FROM notify_receiver
GROUP BY principal_type
ORDER BY principal_type;

SELECT tenant_id, COUNT(*) AS receiver_count
FROM notify_receiver
GROUP BY tenant_id
HAVING COUNT(*) > 1000
ORDER BY receiver_count DESC;

SELECT COUNT(*) AS null_tenant_receiver_count
FROM notify_receiver
WHERE tenant_id IS NULL OR tenant_id = '';
```

若 `notify_receiver` 不存在，先停止并确认 V43/V37 依赖；若 V50 字段或表已存在，不得重复执行迁移，应直接运行 postcheck。

- [x] **Step 2: 编写迁移**

迁移必须按以下顺序执行：

```sql
ALTER TABLE notify_receiver
  ADD COLUMN owner_scope varchar(20) NULL COMMENT 'PLATFORM/TENANT/MERCHANT/STORE/SELF' AFTER tenant_id,
  ADD COLUMN owner_id bigint NULL COMMENT 'MERCHANT/STORE/SELF对应主体ID；TENANT为空' AFTER owner_scope,
  ADD KEY idx_notify_receiver_owner (tenant_id, owner_scope, owner_id);

UPDATE notify_receiver
SET owner_scope = CASE principal_type
      WHEN 'MERCHANT' THEN 'MERCHANT'
      WHEN 'STORE' THEN 'STORE'
      WHEN 'SALESPERSON' THEN 'SELF'
      ELSE 'TENANT'
    END,
    owner_id = CASE principal_type
      WHEN 'MERCHANT' THEN principal_id
      WHEN 'STORE' THEN principal_id
      WHEN 'SALESPERSON' THEN principal_id
      ELSE NULL
    END;

ALTER TABLE notify_receiver
  MODIFY COLUMN owner_scope varchar(20) NOT NULL DEFAULT 'TENANT';

CREATE TABLE notify_subscription (
  id bigint AUTO_INCREMENT PRIMARY KEY,
  tenant_id varchar(20) NOT NULL COMMENT '冗余租户ID，便于审计和清理',
  receiver_id bigint NOT NULL,
  scene varchar(40) NOT NULL,
  enabled tinyint(1) NOT NULL DEFAULT 1,
  channels varchar(500) NOT NULL DEFAULT 'IN_APP',
  create_time datetime NULL,
  update_time datetime NULL,
  UNIQUE KEY uk_notify_subscription_scene (receiver_id, scene),
  KEY idx_notify_subscription_tenant_scene (tenant_id, scene, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接收人场景级通知订阅';

CREATE TABLE notify_scene_policy (
  id bigint AUTO_INCREMENT PRIMARY KEY,
  tenant_id varchar(20) NOT NULL,
  scene varchar(40) NOT NULL,
  enabled tinyint(1) NOT NULL DEFAULT 1,
  allowed_channels varchar(500) NOT NULL,
  digest_time varchar(5) NULL COMMENT 'HH:mm；汇总时区Asia/Shanghai',
  sms_monthly_limit int NULL COMMENT 'NULL使用平台默认；0停用场景短信',
  create_time datetime NULL,
  update_time datetime NULL,
  UNIQUE KEY uk_notify_policy_scene (tenant_id, scene),
  KEY idx_notify_policy_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='企业通知场景治理策略';

ALTER TABLE notify_log
  ADD COLUMN dedupe_key varchar(191) NULL COMMENT '自动投递幂等键；人工重发为空或沿用原日志' AFTER batch_no,
  ADD UNIQUE KEY uk_notify_dedupe (tenant_id, dedupe_key);
```

历史 `scenes` CSV 使用 1..50 的数字派生表拆分，并为每个“接收人 × 场景”插入一行：

```sql
INSERT IGNORE INTO notify_subscription
  (tenant_id, receiver_id, scene, enabled, channels, create_time, update_time)
SELECT r.tenant_id, r.id,
       TRIM(SUBSTRING_INDEX(SUBSTRING_INDEX(r.scenes, ',', n.n), ',', -1)),
       1,
       NULLIF(r.channels, ''),
       COALESCE(r.create_time, NOW()), NOW()
FROM notify_receiver r
JOIN (
  SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5
  UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9 UNION ALL SELECT 10
  UNION ALL SELECT 11 UNION ALL SELECT 12 UNION ALL SELECT 13 UNION ALL SELECT 14 UNION ALL SELECT 15
  UNION ALL SELECT 16 UNION ALL SELECT 17 UNION ALL SELECT 18 UNION ALL SELECT 19 UNION ALL SELECT 20
  UNION ALL SELECT 21 UNION ALL SELECT 22 UNION ALL SELECT 23 UNION ALL SELECT 24 UNION ALL SELECT 25
  UNION ALL SELECT 26 UNION ALL SELECT 27 UNION ALL SELECT 28 UNION ALL SELECT 29 UNION ALL SELECT 30
  UNION ALL SELECT 31 UNION ALL SELECT 32 UNION ALL SELECT 33 UNION ALL SELECT 34 UNION ALL SELECT 35
  UNION ALL SELECT 36 UNION ALL SELECT 37 UNION ALL SELECT 38 UNION ALL SELECT 39 UNION ALL SELECT 40
  UNION ALL SELECT 41 UNION ALL SELECT 42 UNION ALL SELECT 43 UNION ALL SELECT 44 UNION ALL SELECT 45
  UNION ALL SELECT 46 UNION ALL SELECT 47 UNION ALL SELECT 48 UNION ALL SELECT 49 UNION ALL SELECT 50
) n ON n.n <= 1 + CHAR_LENGTH(r.scenes) - CHAR_LENGTH(REPLACE(r.scenes, ',', ''))
WHERE r.scenes IS NOT NULL AND TRIM(r.scenes) <> ''
  AND TRIM(SUBSTRING_INDEX(SUBSTRING_INDEX(r.scenes, ',', n.n), ',', -1)) <> '';
```

若历史 `channels` 为空，插入后执行：

```sql
UPDATE notify_subscription SET channels = 'IN_APP' WHERE channels IS NULL OR channels = '';
```

- [x] **Step 3: 编写 postcheck**

Postcheck 至少返回：

```sql
SELECT owner_scope, COUNT(*) AS receiver_count
FROM notify_receiver GROUP BY owner_scope ORDER BY owner_scope;

SELECT COUNT(*) AS invalid_owner_count
FROM notify_receiver
WHERE owner_scope NOT IN ('PLATFORM', 'TENANT', 'MERCHANT', 'STORE', 'SELF')
   OR (owner_scope IN ('MERCHANT', 'STORE', 'SELF') AND owner_id IS NULL);

SELECT COUNT(*) AS subscription_count,
       COUNT(DISTINCT receiver_id) AS receiver_count
FROM notify_subscription;

SELECT COUNT(*) AS orphan_subscription_count
FROM notify_subscription s
LEFT JOIN notify_receiver r ON r.id = s.receiver_id
WHERE r.id IS NULL OR r.tenant_id <> s.tenant_id;

SELECT COUNT(*) AS null_dedupe_allowed_count FROM notify_log WHERE dedupe_key IS NULL;
```

预期 `invalid_owner_count=0`、`orphan_subscription_count=0`。`null_dedupe_allowed_count` 是历史空值数量，不是错误。

---

## Task 3: 订阅、企业策略和小程序配额查询

**Files:**
- Create: `.../notify/domain/NotifySubscription.java`
- Create: `.../notify/domain/NotifyScenePolicy.java`
- Create: `.../notify/mapper/NotifySubscriptionMapper.java`
- Create: `.../notify/mapper/NotifyScenePolicyMapper.java`
- Create: `.../notify/service/NotifySubscriptionService.java`
- Create: `.../notify/service/NotifyScenePolicyService.java`
- Modify: `.../notify/domain/NotifyReceiver.java`
- Modify: `.../notify/domain/NotifyLog.java`
- Modify: `.../notify/service/MpSubscribeService.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifyScenePolicyServiceTest.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifySubscriptionServiceTest.java`

**Interfaces:**
- Produces: `SceneSelection(String scene, Boolean enabled, List<String> channels)`。
- Produces: `SubscriptionView(String scene, boolean enabled, List<String> channels)`。
- Produces: `PolicySelection(String scene, Boolean enabled, List<String> allowedChannels, String digestTime, Integer smsMonthlyLimit)`。
- Produces: `EffectivePolicy(boolean enabled, Set<String> allowedChannels, String digestTime, Integer smsMonthlyLimit, boolean explicit)`。
- Produces: `NotifySubscriptionService.listViews(Long receiverId)`、`replaceSceneSelections(NotifyReceiver, List<SceneSelection>)`、`saveScene(NotifyReceiver, SceneSelection)`、`enabledChannels(Long receiverId, String scene)`。
- Produces: `NotifyScenePolicyService.effective(String tenantId, String scene)`、`saveTenantPolicies(String tenantId, List<PolicySelection>)`、`filterChannels(String tenantId, String scene, Set<String> channels)`。
- Produces: `MpSubscribeService.hasQuota(String tenantId, NotifyPrincipal principal, String scene)`。

- [x] **Step 1: 写策略失败测试**

```java
@ExtendWith(MockitoExtension.class)
class NotifyScenePolicyServiceTest {
    @Mock private NotifyScenePolicyMapper policyMapper;
    @Mock private NotifyLogMapper logMapper;
    private NotifyScenePolicyService service;

    @BeforeEach
    void setUp() {
        service = new NotifyScenePolicyService(policyMapper, logMapper, new NotifySceneCatalog());
    }

    @Test
    void missingRowUsesCatalogDefaultsAndDailyDigestTime() {
        when(policyMapper.selectOne(any())).thenReturn(null);
        EffectivePolicy policy = service.effective("100001", "commission_daily");
        assertTrue(policy.enabled());
        assertEquals("22:00", policy.digestTime());
        assertFalse(policy.explicit());
    }

    @Test
    void savedPolicyIntersectsChannelsAndRejectsInvalidTime() {
        NotifyScenePolicy row = new NotifyScenePolicy();
        row.setEnabled(true);
        row.setAllowedChannels("IN_APP,SMS");
        row.setDigestTime("21:30");
        when(policyMapper.selectOne(any())).thenReturn(row);
        assertEquals(Set.of("IN_APP"), service.filterChannels(
            "100001", "sale_reported", Set.of("IN_APP", "SMS")));
        assertThrows(ServiceException.class, () -> service.validateDigestTime("24:00"));
        assertThrows(ServiceException.class, () -> service.validateDigestTime("9:30"));
    }
}
```

`filterChannels` 对 `sale_reported` 还会先经过目录允许集合，因此即使策略保存了 `SMS`，结果也只能保留 `IN_APP`。

- [x] **Step 2: 运行确认失败**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=NotifyScenePolicyServiceTest,NotifySubscriptionServiceTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 类不存在导致编译失败。

- [x] **Step 3: 实现实体和 Mapper**

两个实体使用 `@Data`、`@TableName`、`@TableId(type = IdType.AUTO)`；`Boolean enabled` 映射 `tinyint(1)`，`LocalDateTime createTime/updateTime`。`NotifyReceiver` 增加：

```java
private String ownerScope;
private Long ownerId;
```

`NotifyLog` 增加 `private String dedupeKey;`。Mapper 均继承 `BaseMapper<T>`，不加自定义 SQL。

- [x] **Step 4: 实现订阅 upsert 与旧列同步**

`NotifySubscriptionService` 注入 `NotifySubscriptionMapper`、`NotifyReceiverMapper`、`NotifySceneCatalog`。所有查询使用 `TenantHelper.ignore` 并显式带 `tenantId`；`receiverId` 必须先验证属于该租户。

保存单个场景时：

1. `catalog.requireConfigurable(scene, ownerScope)`；`TENANT` 接收人只能保存 TENANT 场景。
2. `enabled=true` 时通道不能为空，且必须是 `definition.receiverChannels()` 的子集。
3. 按 `receiverId+scene` 查找；存在则更新，不存在则插入。
4. 调用 `syncLegacyColumns(receiver)`：查询该接收人所有 `enabled=true` 的订阅，`scenes` 为场景去重 CSV，`channels` 为所有启用通道的并集 CSV，然后 `receiverMapper.updateById`。

`replaceSceneSelections` 用于 Admin 整体编辑：先把该接收人现有订阅全部设为 `enabled=false`，再逐项调用同一个 upsert 逻辑，最后只同步一次旧列。未出现在请求中的场景视为关闭，而不是删除历史行。

`enabledChannels` 在无行或 `enabled=false` 时返回 `Set.of()`；不得回退读取 `receiver.scenes/channels`。

- [x] **Step 5: 实现企业策略**

无策略行时：`enabled=true`，允许通道取目录 `allowedChannels`；`digestTime` 对 `MERCHANT/STORE` 日报为 `21:30`，对 `SELF` 日报为 `22:00`，其他为 `null`；`smsMonthlyLimit=null`。

保存时只接受 `configurable=true` 的场景；`enabled=true` 时至少保留一个合法通道；`digestTime` 必须为空或严格匹配 `^([01]\d|2[0-3]):[0-5]\d$`；`smsMonthlyLimit` 不得小于 0。按 `tenantId+scene` upsert。

`filterChannels` 依次应用：场景策略 `enabled`、目录 `allowedChannels`、策略 `allowedChannels`。若结果含 `SMS` 且 `smsMonthlyLimit != null`，统计本月 `notify_log` 中同租户、同场景、`channel=SMS` 的记录数（成功和失败均计数）；达到上限则移除 `SMS`。`null` 暂不新增平台默认限额，沿用现有平台短信配置。

- [x] **Step 6: 增加配额查询并测试**

`MpSubscribeService.hasQuota` 先按 `tenantId+principalType+principalId+status=0` 查绑定；无绑定返回 `false`。再按绑定 ID 集合、`scene`、`remaining > 0` 统计配额。该方法只读取，不扣减配额；真正发送仍由现有 `send` 扣减。

补充 `NotifySubscriptionServiceTest`：保存 `sale_reported` 到 TENANT 接收人必须抛“不属于当前配置层级”；保存 `risk_alert` 后旧 `scenes/channels` 同步；无订阅行时 `enabledChannels` 返回空集合。

Run:

```bash
mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=NotifyScenePolicyServiceTest,NotifySubscriptionServiceTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 全部通过。

---

## Task 4: 门店端主体解析与越权防护

**Files:**
- Create: `.../notify/service/NotifySubjectService.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifySubjectServiceTest.java`

**Interfaces:**
- Produces: `ManagedNotifySubject(String tenantId, String ownerScope, Long ownerId, String principalType, Long principalId, String displayName, Long selectedStoreId)`。
- Produces: `StoreOption(Long id, String code, String name)`。
- Produces: `NotifySubjectService.resolve(StoreLoginUser user, Long requestedStoreId)`、`manageableStores(StoreLoginUser user)`。

- [x] **Step 1: 写权限失败测试**

```java
@ExtendWith(MockitoExtension.class)
class NotifySubjectServiceTest {
    @Mock private StoreMapper storeMapper;
    private NotifySubjectService service;

    @BeforeEach
    void setUp() { service = new NotifySubjectService(storeMapper); }

    @Test
    void merchantCanManageOwnStore() {
        Store store = store(12L, 33L, "100001");
        when(storeMapper.selectOne(any())).thenReturn(store);
        StoreLoginUser user = merchantUser(33L);

        ManagedNotifySubject subject = service.resolve(user, 12L);

        assertEquals(NotifyOwnerScope.STORE, subject.ownerScope());
        assertEquals(12L, subject.ownerId());
        assertEquals(NotifyPrincipal.STORE, subject.principalType());
    }

    @Test
    void merchantCannotManageAnotherMerchantsStore() {
        when(storeMapper.selectOne(any())).thenReturn(store(12L, 99L, "100001"));
        assertThrows(ServiceException.class,
            () -> service.resolve(merchantUser(33L), 12L));
    }

    @Test
    void storeCannotSwitchToAnotherStore() {
        assertThrows(ServiceException.class,
            () -> service.resolve(storeUser(12L), 13L));
    }

    @Test
    void staffCannotSubmitStoreOrSalespersonId() {
        StoreLoginUser user = staffUser(88L, 12L);
        assertThrows(ServiceException.class, () -> service.resolve(user, 12L));
        ManagedNotifySubject self = service.resolve(user, null);
        assertEquals(88L, self.principalId());
        assertEquals(NotifyOwnerScope.SELF, self.ownerScope());
    }

    private StoreLoginUser merchantUser(Long merchantId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.MERCHANT);
        user.setMerchantId(merchantId);
        return user;
    }

    private StoreLoginUser storeUser(Long storeId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STORE);
        user.setStoreId(storeId);
        return user;
    }

    private StoreLoginUser staffUser(Long salespersonId, Long storeId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STAFF);
        user.setSalespersonId(salespersonId);
        user.setStoreId(storeId);
        return user;
    }

    private Store store(Long id, Long merchantId, String tenantId) {
        Store store = new Store();
        store.setId(id);
        store.setMerchantId(merchantId);
        store.setTenantId(tenantId);
        store.setName("测试门店");
        return store;
    }
}
```

另加企业员工测试：`EMPLOYEE` 解析为 `SYS_USER`，`ownerId=userId`，传入任何 `storeId` 均拒绝。

`StoreLoginUser` 继承的 `tenantId/userId` 使用 `setTenantId/setUserId`；上述夹具不需要 Mock 登录静态方法，因为 `resolve` 只读取传入用户。

- [x] **Step 2: 运行确认失败**

Run: `mvn -pl ruoyi-modules/fawrs-business -am -Dtest=NotifySubjectServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`

Expected: `NotifySubjectService` 不存在。

- [x] **Step 3: 实现解析规则**

`MERCHANT` 且 `requestedStoreId == null`：返回 `MERCHANT`，`ownerId/principalId=merchantId`。传入门店时按 `id+tenantId` 查询，并核对 `store.merchantId`；查询不到统一报“门店不存在或无权管理”，避免泄露其他租户门店是否存在。

`STORE`：`requestedStoreId` 只能为 `null` 或当前 `storeId`；返回 `STORE`。`STAFF`：拒绝非空 `requestedStoreId`，返回 `SELF/SALESPERSON/salespersonId`。`EMPLOYEE`：拒绝非空 `requestedStoreId`，返回 `SELF/SYS_USER/userId`。

`manageableStores` 对商家按 `tenantId+merchantId+status=0` 查询并按 ID 排序；门店返回当前门店单元素列表（名称优先使用登录快照）；其他身份返回空列表。

- [x] **Step 4: 运行测试确认通过**

Run the same Maven command. Expected: 5 个以上权限测试通过。

---

## Task 5: 偏好编排、Admin/Store API 和接收人权限收口

**Files:**
- Create: `.../notify/service/NotifyPreferenceService.java`
- Modify: `.../notify/controller/NotifyCenterController.java`
- Modify: `.../notify/controller/StoreNotifyController.java`
- Modify: `.../notify/service/NotifyReceiverService.java`
- Modify: `.../risk/service/RiskRecipientService.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifyPreferenceServiceTest.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifyReceiverServiceTest.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifyCenterControllerTest.java`

**Interfaces:**
- Produces: `ScenePreferenceView`，字段为 `scene,name,description,ownerScope,frequency,configurable,enabled,channels,allowedChannels,digestTime,mpAuthorized`。
- Produces: `StorePreferenceView(String ownerScope, Long ownerId, Long selectedStoreId, List<StoreOption> stores, List<ScenePreferenceView> scenes)`。
- Produces: `NotifyPreferenceService.storePreferences(StoreLoginUser user, Long storeId)`、`saveStorePreference(StoreLoginUser user, SaveStorePreference command)`。
- Produces: `NotifyPreferenceService.tenantSubscriptions(String tenantId, Long receiverId)`、`saveTenantSubscriptions(String tenantId, Long receiverId, List<SceneSelection>)`。

- [x] **Step 1: 写偏好服务失败测试**

```java
@Test
void storeViewUsesOnlyStoreScenesAndDoesNotExposeTenantScenes() {
    ManagedNotifySubject subject = new ManagedNotifySubject(
        "100001", NotifyOwnerScope.STORE, 12L,
        NotifyPrincipal.STORE, 12L, "门店甲", 12L);
    when(receiverMapper.selectOne(any())).thenReturn(receiver(subject));
    when(subscriptionMapper.selectList(any())).thenReturn(List.of());

    StorePreferenceView view = service.storePreferences(storeUser(12L), null);

    assertTrue(view.scenes().stream().allMatch(item -> NotifyOwnerScope.STORE.equals(item.ownerScope())));
    assertTrue(view.scenes().stream().noneMatch(item -> "low_balance".equals(item.scene())));
}

@Test
void enablingMpSubscribeRequiresFreshWechatAuthorization() {
    ManagedNotifySubject subject = selfStaff();
    when(mpSubscribeService.hasQuota(eq("100001"), any(), eq("sale_reported"))).thenReturn(false);

    assertThrows(ServiceException.class, () -> service.saveStorePreference(
        staffUser(88L, 12L),
        new SaveStorePreference(null, "sale_reported", true, List.of("MP_SUBSCRIBE"))));
}
```

第二个测试在目录尚未开放 `sale_reported` 时会先得到“尚未接入”，因此测试使用 `@Mock NotifySceneCatalog`，让 `requireConfigurable` 返回一个 `configurable=true` 的 SELF 定义；生产目录仍保持 `false`，直到真实事件接入。另写测试验证生产目录下未开放场景不能保存。

测试夹具固定为：

```java
private StoreLoginUser staffUser(Long salespersonId, Long storeId) {
    StoreLoginUser user = new StoreLoginUser();
    user.setTenantId("100001");
    user.setIdentity(StoreIdentities.STAFF);
    user.setSalespersonId(salespersonId);
    user.setStoreId(storeId);
    return user;
}

private NotifyReceiver receiver(ManagedNotifySubject subject) {
    NotifyReceiver row = new NotifyReceiver();
    row.setId(70L);
    row.setTenantId(subject.tenantId());
    row.setOwnerScope(subject.ownerScope());
    row.setOwnerId(subject.ownerId());
    row.setPrincipalType(subject.principalType());
    row.setPrincipalId(subject.principalId());
    row.setChannels("IN_APP");
    row.setScenes("");
    row.setStatus("0");
    return row;
}
```

`storePreferences` 测试还需 mock `storeMapper` 返回当前门店，或直接构造 `NotifySubjectService` 的 mock 并让 `resolve` 返回上述 `subject`；推荐后者，把本任务断言集中在视图编排，主体归属已由 Task 4 独立覆盖。

- [x] **Step 2: 运行确认失败**

Run: `mvn -pl ruoyi-modules/fawrs-business -am -Dtest=NotifyPreferenceServiceTest,NotifyReceiverServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`

Expected: `NotifyPreferenceService` 不存在，且原接收人测试因新增依赖/权限规则失败。

- [x] **Step 3: 实现接收人查找和视图**

`ensureReceiver(subject)` 按 `tenantId+principalType+principalId` 查最早一条；不存在时创建 `status=0`、`channels=IN_APP`、`scenes=''`、正确 `ownerScope/ownerId` 的接收人。商家/门店通过 `NotifyDirectoryService.resolve` 补齐名称和手机号；店员不补手机号。历史接收人的归属字段与当前主体不一致时，在保存偏好前修正为当前登录主体。

`storePreferences` 使用 `NotifySubjectService.resolve` 和 `manageableStores`；目录只返回当前 `ownerScope` 的场景。`configurable=false` 的场景固定 `enabled=false`、`channels=List.of()`，并显示策略默认值。`mpAuthorized` 由 `MpSubscribeService.hasQuota` 计算；查询失败按 `false` 处理，不影响站内消息展示。

保存时重新解析主体，忽略请求中的身份字段；调用 `catalog.requireConfigurable`，校验通道和企业策略。若新增 `MP_SUBSCRIBE` 且原订阅未启用 MP，必须通过 `hasQuota`；已经启用且只是保持 MP 时，不因配额消耗而阻止其他通道修改。

- [x] **Step 4: 收紧 Admin 接收人**

`NotifyReceiverService.list/delete` 增加 `owner_scope=TENANT`。`save` 对非空 `principalType` 只允许 `SYS_USER`；出现 `MERCHANT/STORE/SALESPERSON` 时抛出：

```text
商家、门店和店员由对应账号自行管理通知偏好，企业不能代为固定订阅
```

新建和编辑均强制 `ownerScope=TENANT`、`ownerId=null`。保存后调用 `replaceSceneSelections`，把旧 `scenes/channels` 转为场景订阅。原“绑定店员”测试改为断言拒绝；新增 SYS_USER 联系人仍能自动带出姓名、手机号和企微字段。

`RiskRecipientService.save` 保留仅 SYS_USER/外部联系人的现有规则，保存后调用 `saveScene(risk_alert, enabled=true, channels=body.channels)`，避免风控页和通知中心互相覆盖。

- [x] **Step 5: 暴露接口**

Admin Controller 增加：

```text
GET  /fawrs/notify/scene-catalog
GET  /fawrs/notify/subscriptions?receiverId={id}
PUT  /fawrs/notify/subscriptions
GET  /fawrs/notify/scene-policies
PUT  /fawrs/notify/scene-policies
```

权限沿用 `fawrs:notify:list`（GET）和 `fawrs:notify:config`（PUT）。`GET /principals` 只返回 `SYS_USER`，不再返回商家、门店、店员分组。

Store Controller 增加：

```text
GET /store-api/notify/preferences?storeId={optional}
PUT /store-api/notify/preferences
```

请求体：

```json
{
  "storeId": null,
  "scene": "sales_daily_store",
  "enabled": true,
  "channels": ["IN_APP"]
}
```

`StoreNotifyController` 不再自行把所有身份直接映射成 principal 后保存，而是把 `FawrsLoginHelper.current()` 交给 `NotifyPreferenceService`。

- [x] **Step 6: 运行后端通知测试**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='org.dromara.fawrs.notify.*,org.dromara.fawrs.risk.*' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 通知和风控测试全部通过；若 Mockito 构造函数变化，同步更新测试初始化，不删除原断言。

---

## Task 6: 自动投递切换到订阅和企业策略

**Files:**
- Modify: `.../notify/service/NotifyDeliveryService.java`
- Modify: `.../notify/service/NotifySceneService.java`
- Modify: `.../risk/service/RiskNotificationService.java`
- Test: `.../src/test/java/org/dromara/fawrs/notify/NotifySceneServiceTest.java`
- Test: `.../src/test/java/org/dromara/fawrs/risk/RiskNotificationServiceTest.java`

**Interfaces:**
- Produces: 精确签名 `public List<NotifyLog> deliverChannels(String tenantId, NotifyReceiver receiver, String batchNo, String title, String content, String bizType, String bizId, String link, Collection<String> channels)`。现有 `deliver(tenantId, receiver, batchNo, title, content, bizType, bizId, link)` 解析 `receiver.channels` 后委托该方法。

- [x] **Step 1: 写失败测试**

```java
@Test
void configuredSceneUsesOnlySubscriptionChannelsAndPolicySwitch() {
    NotifyReceiver receiver = tenantReceiver(7L, "IN_APP,SMS");
    when(receiverMapper.selectList(any())).thenReturn(List.of(receiver));
    when(subscriptionService.enabledChannels(7L, "low_balance"))
        .thenReturn(Set.of("IN_APP", "SMS"));
    when(policyService.filterChannels(eq("100001"), eq("low_balance"), any()))
        .thenReturn(Set.of("IN_APP"));

    sceneService.sendConfigured("100001", "low_balance", Map.of("balance", "1"));

    verify(deliveryService).deliverChannels(eq("100001"), eq(receiver), anyString(),
        anyString(), anyString(), eq("low_balance"), isNull(), isNull(), anyCollection());
}

@Test
void disabledPolicyDoesNotFallBackToLegacyGlobalSender() {
    when(policyService.effective("100001", "low_balance"))
        .thenReturn(new EffectivePolicy(false, Set.of(), null, null, true));
    assertTrue(sceneService.sendConfigured("100001", "low_balance", Map.of()));
    verifyNoInteractions(deliveryService);
    verify(notifyService, never()).send(anyString(), anyString(), anyMap());
}
```

风控测试增加：历史 `MERCHANT/STORE/SALESPERSON` 接收人即使状态正常且旧 `scenes` 含 `risk_alert`，也不会进入实际投递；企业策略移除 `SMS` 后，升级短信不发送。

- [x] **Step 2: 运行确认失败**

Run: `mvn -pl ruoyi-modules/fawrs-business -am -Dtest=NotifySceneServiceTest,RiskNotificationServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`

Expected: 新方法不存在或断言失败。

- [x] **Step 3: 改造计费/通用场景**

先读取 `EffectivePolicy`。策略关闭时立即返回 `true`，表示已处理，禁止 `BillingNotifyService` 再走旧全局兜底。策略开启时查询 `status=0` 且 `owner_scope=TENANT` 的接收人，逐个读取订阅通道并应用 `filterChannels`；通道为空则跳过，不读取旧 `scenes/channels`。

机器人仍由 `NotifyBotService.sendScene` 处理；只有策略允许 `WECOM_BOT` 时调用。只要本租户存在企业接收人或存在显式策略，`sendConfigured` 就返回 `true`，避免“未订阅某场景”反而触发旧全局短信；完全没有接收人且无显式策略时保留原有 `false` 兼容兜底。

- [x] **Step 4: 改造风控**

查询固定接收人时增加 `owner_scope=TENANT`。对每个接收人调用 `enabledChannels`，再与本次风控动作请求的通道集合及企业策略求交集；`hasDeliverableTarget` 也必须使用求交后的结果，避免没有实际目标却生成风险处理链接。升级短信同样经过订阅和策略，不允许绕过。

`QrcodeRiskRecipient` 增加归属字段但不改变表名。`RiskRecipientService.list` 仍可返回历史非 TENANT 记录供企业识别并解绑，但 `RiskNotificationService` 不再向其投递。

- [x] **Step 5: 运行通知和风控全量测试**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am test
```

Expected: 全部测试通过；记录实际测试数量，不得跳过失败用例。

---

## Task 7: Admin 场景选项、接收人偏好和企业策略界面

**Files:**
- Modify: `admin/src/api/fawrs/notify.ts`
- Modify: `admin/src/views/fawrs/notify/notifyUtils.ts`
- Modify: `admin/src/views/fawrs/notify/notifyUtils.test.ts`
- Modify: `admin/src/views/fawrs/notify/index.vue`

**Interfaces:**
- Consumes: Task 1 的 `NotifySceneDefinition` JSON 和 Task 5/6 的三个 Admin API。
- Produces: `PolicyFormRow { scene: string; enabled: boolean; allowedChannels: string[]; digestTime?: string; smsMonthlyLimit?: number | null }`。
- Produces: `validatePolicyRows(rows: PolicyFormRow[]): string | null`、`toggleChannel(channels: string[], channel: string, checked: boolean): string[]`、`configurableScenes(definitions: SceneDefinition[], ownerScope: string): SceneDefinition[]`。

- [x] **Step 1: 写工具函数失败测试**

```ts
import { describe, expect, it } from 'vitest';
import { configurableScenes, toggleChannel, validatePolicyRows } from './notifyUtils';

describe('notification preference utils', () => {
  it('toggles channels without duplicates', () => {
    expect(toggleChannel(['IN_APP'], 'SMS', true)).toEqual(['IN_APP', 'SMS']);
    expect(toggleChannel(['IN_APP', 'SMS'], 'SMS', false)).toEqual(['IN_APP']);
  });

  it('rejects enabled policy without channel and malformed digest time', () => {
    expect(validatePolicyRows([{ scene: 'risk_alert', enabled: true, allowedChannels: [], digestTime: '' }]))
      .toContain('至少选择一个通道');
    expect(validatePolicyRows([{ scene: 'commission_daily', enabled: true, allowedChannels: ['IN_APP'], digestTime: '9:30' }]))
      .toContain('HH:mm');
    expect(validatePolicyRows([{ scene: 'risk_alert', enabled: true, allowedChannels: ['IN_APP'], smsMonthlyLimit: -1 }]))
      .toContain('不能小于 0');
  });

  it('filters backend catalog by owner and configurable flag', () => {
    const rows = configurableScenes([
      { scene: 'low_balance', ownerScope: 'TENANT', configurable: true },
      { scene: 'sale_reported', ownerScope: 'SELF', configurable: false },
      { scene: 'sales_daily_store', ownerScope: 'STORE', configurable: true }
    ], 'TENANT');
    expect(rows.map((row) => row.scene)).toEqual(['low_balance']);
  });
});
```

同时修改现有 `only offers notification events that are actually wired` 测试：删除对 `SUBSCRIBABLE_SCENE_OPTIONS` 的导入和断言，改用上例的 `configurableScenes`；`sceneLabel` 的历史名称兜底断言保留。

- [x] **Step 2: 运行确认失败**

```bash
cd admin
pnpm vitest run src/views/fawrs/notify/notifyUtils.test.ts
```

Expected: `toggleChannel` 和 `validatePolicyRows` 未导出。

- [x] **Step 3: 增加 API 类型和请求**

在 `notify.ts` 定义 `NotifySceneDefinition`、`NotifySubscription`、`NotifyScenePolicy`，并实现：

```ts
export function getNotifySceneCatalog(): AxiosPromise<NotifySceneDefinition[]> {
  return request({ url: '/fawrs/notify/scene-catalog', method: 'get' });
}
export function getNotifySubscriptions(receiverId: number): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/subscriptions', method: 'get', params: { receiverId } });
}
export function saveNotifySubscriptions(receiverId: number, subscriptions: NotifySubscription[]): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/subscriptions', method: 'put', data: { receiverId, subscriptions } });
}
export function getNotifyScenePolicies(): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/scene-policies', method: 'get' });
}
export function saveNotifyScenePolicies(policies: NotifyScenePolicy[]): AxiosPromise<any> {
  return request({ url: '/fawrs/notify/scene-policies', method: 'put', data: { policies } });
}
```

- [x] **Step 4: 改造页面**

1. `sceneOptions` 改为从 `getNotifySceneCatalog()` 加载，使用 `configurableScenes(catalog, 'TENANT')` 填充接收人场景下拉；模板和机器人场景也从目录读取，不得继续维护 `SUBSCRIBABLE_SCENE_OPTIONS` 常量。
2. 接收人表格增加“场景偏好”按钮。抽屉显示该接收人的场景及通道复选框，选项来自对应场景 `receiverChannels`；保存调用 `PUT /subscriptions`。
3. 新增“企业策略”页签：按归属分组显示场景名称、说明、启用开关、允许通道、日报时间和短信月限额。`configurable=false` 的行只读并显示“事件尚未接入”，不得提交。
4. 接收人新增弹窗顶部提示：“此处仅维护企业内部账号；商家、门店、店员请登录各自门店端管理通知。”主体选择只请求 `type=SYS_USER`。
5. `sceneLabel` 优先使用目录中的 `name`，历史日志才使用本地兜底名称；本地映射不再作为可订阅场景来源。

- [x] **Step 5: 运行 Admin 测试、类型检查和构建**

```bash
cd admin
pnpm vitest run src/views/fawrs/notify/notifyUtils.test.ts
pnpm eslint src/api/fawrs/notify.ts src/views/fawrs/notify/index.vue src/views/fawrs/notify/notifyUtils.ts src/views/fawrs/notify/notifyUtils.test.ts
pnpm build:prod
```

Expected: 测试通过、ESLint 无错误、生产构建成功。

---

## Task 8: 门店端“通知设置”和整体验证

**Files:**
- Modify: `app/src/api/notify.ts`
- Create: `app/src/pages/notify/preferenceUtils.ts`
- Create: `app/src/pages/notify/preferenceUtils.test.ts`
- Create: `app/src/pages/notify/settings.vue`
- Modify: `app/src/pages.json`
- Modify: `app/src/pages/my/index.vue`

**Interfaces:**
- Consumes: `GET/PUT /store-api/notify/preferences`。
- Produces: `nextChannels(current, channel, checked)`、`visibleScenes(scenes)`、`storePickerOptions(stores)` 三个纯函数。

- [x] **Step 1: 写纯函数失败测试**

```ts
import test from 'node:test';
import assert from 'node:assert/strict';
import { nextChannels, visibleScenes } from './preferenceUtils';

test('channel toggle keeps one canonical order and avoids duplicates', () => {
  assert.deepEqual(nextChannels(['IN_APP'], 'MP_SUBSCRIBE', true), ['IN_APP', 'MP_SUBSCRIBE']);
  assert.deepEqual(nextChannels(['IN_APP', 'MP_SUBSCRIBE'], 'MP_SUBSCRIBE', false), ['IN_APP']);
});

test('planned scenes remain visible but are not editable', () => {
  const rows = visibleScenes([
    { scene: 'sale_reported', configurable: false, enabled: false, channels: [] },
    { scene: 'sales_daily_store', configurable: true, enabled: true, channels: ['IN_APP'] }
  ]);
  assert.equal(rows.length, 2);
  assert.equal(rows[0].editable, false);
  assert.equal(rows[1].editable, true);
});
```

- [x] **Step 2: 运行确认失败**

```bash
cd app
./node_modules/.bin/esbuild src/pages/notify/preferenceUtils.test.ts \
  --bundle --platform=node --format=esm --outfile=/tmp/fawrs-preference.test.mjs
node --test /tmp/fawrs-preference.test.mjs
```

Expected: esbuild 报找不到 `./preferenceUtils`。

- [x] **Step 3: 实现 API 和纯函数**

`app/src/api/notify.ts` 增加 `NotifyPreferenceScene`、`NotifyPreferenceView` 和：

```ts
export function getNotifyPreferences(storeId?: number): Promise<NotifyPreferenceView> {
  const query = storeId ? `?storeId=${storeId}` : '';
  return request<NotifyPreferenceView>({ url: `/store-api/notify/preferences${query}` });
}

export function saveNotifyPreference(data: {
  storeId?: number;
  scene: string;
  enabled: boolean;
  channels: string[];
}): Promise<void> {
  return request<void>({ url: '/store-api/notify/preferences', method: 'PUT', data });
}
```

`nextChannels` 按 `IN_APP,MP_SUBSCRIBE,WECHAT_MP,SMS` 固定顺序返回；`visibleScenes` 为每行增加 `editable=configurable`，不隐藏规划中场景。

- [x] **Step 4: 实现设置页和入口**

页面包含：

- 商家身份的“当前管理主体”选择：商家本人或旗下门店；切换后重新 GET。
- 当前身份说明：店员显示“仅管理我的通知”，门店显示门店名，企业员工显示个人作业通知。
- 场景卡片：名称、说明、开关、通道复选框、日报时间；不可配置场景显示“即将开放”。
- 开启 `MP_SUBSCRIBE` 时，先从 `getSubscribeOptions()` 找到该场景模板，调用 `uni.requestSubscribeMessage`；用户接受后 `uni.login` 并调用现有 `bindNotifySubscribe`，再 PUT 偏好。用户拒绝时不勾选 MP，并提示“未获得订阅授权”。
- 保存失败时重新加载服务端偏好，不保留虚假的开启状态。

`pages.json` 注册 `pages/notify/settings`，标题“通知设置”；“我的”页在“消息中心”下增加“通知设置”入口，调用 `uni.navigateTo({ url: '/pages/notify/settings' })`。

- [x] **Step 5: 运行 App 测试和双端构建**

```bash
cd app
./node_modules/.bin/esbuild src/pages/notify/preferenceUtils.test.ts \
  --bundle --platform=node --format=esm --outfile=/tmp/fawrs-preference.test.mjs
node --test /tmp/fawrs-preference.test.mjs
npm run type-check
npm run build:h5
npm run build:mp-weixin
```

Expected: 两个纯函数测试通过，类型检查、H5 和微信小程序构建成功。不得把构建成功描述为真实微信授权或真机验收。

- [ ] **Step 6: 全量回归和迁移复核**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am test

cd ../admin
pnpm vitest run
pnpm eslint src/api/fawrs/notify.ts src/views/fawrs/notify src/views/fawrs/risk
pnpm build:prod

cd ../app
npm run type-check
```

记录后端测试总数、Admin 测试文件数和失败数。随后人工核对：

1. 企业 Admin 只看到企业内部系统账号和外部联系人，看不到商家/门店/店员固定接收人。
2. 商家登录可切换本商家门店；请求其他商家 `storeId` 被拒绝。
3. 门店、店员、企业员工请求其他主体 ID 均被拒绝。
4. 关闭 `low_balance` 策略后不产生旧全局兜底短信；移除某通道后该通道不发送。
5. 重发失败日志仍可用，且不受 `dedupe_key` 唯一键阻挡。
6. 在测试库执行 V50 preflight、迁移、postcheck；不连接生产 RDS。

真实企微、短信、公众号和小程序订阅消息仍需测试账号验收；未完成前不得宣称所有通道已在线上可达。

### 2027-01-01 自动化验证记录

- 后端 `fawrs-business`：364 项测试通过，0 失败、0 错误、0 跳过。
- Admin：18 个 Vitest 文件、84 项测试通过；通知与风控相关文件 ESLint 0 问题；`pnpm build:prod` 成功。
- App：3 项偏好纯函数测试通过；`npm run type-check`、`build:h5`、`build:mp-weixin` 均成功。
- 额外修复：个人与企业岗位接收人按 `owner_scope` 隔离；手动发送仅允许 `TENANT` 接收人；风控编辑拒绝非 `TENANT` 记录。
- 用户反馈目标库已执行 V50 迁移；随后通过 `127.0.0.1:13307` 对 `fawrs` 库执行只读复核：`invalid_owner_count=0`、`orphan_subscription_count=0`，字段定义正确。
- 当前 `notify_receiver` 为空，因此 `subscription_count=0`、`receiver_count=0` 符合现状；`notify_subscription`、`notify_scene_policy` 及 `uk_notify_subscription_scene`、`uk_notify_policy_scene`、`uk_notify_dedupe` 均存在。
- 尚未完成：页面人工权限矩阵和真实企微、短信、公众号、小程序订阅消息验收。数据库复核只执行 SELECT，未修改业务数据。

---

## Self-Review Checklist

- 场景目录、归属字段、订阅表、策略表、幂等键和 preflight/postcheck：Task 1、2。
- 企业/商家/门店/个人权限矩阵：Task 4、5、6。
- Admin 场景过滤、接收人归属和策略配置：Task 5、7。
- 商家旗下门店管理入口：Task 4、5、8。
- 店员仅个人偏好、小程序主动授权、短信限制：Task 1、5、8。
- 自动投递读取订阅和策略、历史风控非租户主体不再投递：Task 6。
- 旧 `scenes/channels` 事务同步：Task 3、5。
- 汇总任务、逐单佣金事件、销售/佣金日报、资金异常和二期仓库场景不在本计划内；后续计划必须等对应事件真正接入后再把 `configurable` 改为 `true`。
- 平台全局运维场景的独立接收人接口在平台告警计划中实现；本计划不改变现有平台跨租户日志查看和重发。

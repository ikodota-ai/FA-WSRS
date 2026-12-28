# 顾客定位 Phase D Implementation Plan

> **For agentic workers:** 本会话无 `executing-plans` 技能，按本计划内联执行；不自动提交、推送或打生产包。

> 执行状态（2026-12-29）：Task 1–5 已完成代码与本地验证；业务测试 196 项通过，Admin 生产构建通过，MySQL 5.7 已顺序执行 V1–V39，OEM 空库种子回导验证通过。

**Goal:** 在顾客领奖 H5 中按活动采集一次低精度定位或拒绝原因，并在 `REQUIRED` 策略下由服务端阻止无有效定位的出款请求。

**Architecture:** V39 为 `qrcode_activity` 增加 `location_policy`，新增 `qrcode_location_record`。公开上报接口只信任验签后的码、票据和服务端解析的租户/周期/绑定关系；领奖页使用一次性浏览器定位尝试，创建支付单前再次检查同码、同周期、同企微绑定的近期成功记录。后台码详情展示定位审计，180 天后清理。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Redis、服务端渲染 HTML/JavaScript、Vue 3/Element Plus、JUnit 5/Mockito。

## Global Constraints

- 策略值仅允许 `DISABLED / BEST_EFFORT / REQUIRED`；空值按 `BEST_EFFORT`。
- 浏览器参数固定 `enableHighAccuracy=false`、`timeout=5000`、`maximumAge=300000`；拒绝后本会话不自动重复弹窗，只能由顾客点击重试。
- 经纬度最多保存 3 位小数，不保存持续轨迹；默认保留 180 天。
- 公开接口必须验证 `c/s` 签名；有 `token` 时还必须解析票据并确认属于同一码。
- 服务端重新确定租户、周期、顾客和绑定，不接受客户端传入这些字段。
- `BEST_EFFORT` 的拒绝、超时、不支持或上报失败均不阻断领奖；`REQUIRED` 缺少近期成功定位时，在创建支付单前拒绝。
- 已有处理中/未知支付单的幂等返回先于定位检查，避免重复查询或重复出款。
- 不新增菜单权限；活动编辑复用 `fawrs:qrcode:edit`，定位审计复用 `fawrs:qrcode:list`。
- V39 先提供预检 SQL；不修改已执行的 V38。

---

### Task 1: V39 Schema and Activity Policy

**Files:**
- Create: `server/script/sql/fawrs/V39__customer_location.sql`
- Create: `deploy/location-v39-preflight.sql`
- Modify: `QrcodeActivity.java`, `QrcodeActivityService.java`
- Test: `src/test/java/org/dromara/fawrs/qrcode/QrcodeLocationPolicyTest.java`

**Interfaces:**
- Produces: `QrcodeActivity.LOCATION_DISABLED/BEST_EFFORT/REQUIRED`, `normalizeLocationPolicy(String)`, `locationPolicyOrDefault()`.

- [ ] 先写策略测试：`null/"" -> BEST_EFFORT`，三个合法值原样返回，非法值抛出 `ServiceException`。
- [ ] 运行测试并确认因方法不存在而失败。
- [ ] 增加策略常量和规范化方法；创建、编辑活动时保存 `locationPolicy`。
- [ ] 编写 V39：`qrcode_activity.location_policy varchar(16) not null default 'BEST_EFFORT'`；新建定位表及 `(tenant_id,code_id,create_time)`、`(tenant_id,cycle_id,bind_id,status,create_time)` 索引。
- [ ] 在一次性 MySQL 5.7 临时库完整执行 V1–V39，验证列、表和索引。

### Task 2: Signed Public Report and H5 Capture

**Files:**
- Create: `QrcodeLocationRecord.java`, `QrcodeLocationRecordMapper.java`, `QrcodeLocationRateLimiter.java`, `QrcodeLocationService.java`, `QrcodeLocationController.java`, `QrcodeLocationReportBody.java`
- Modify: `application.yml`, `LandingModel.java`, `QrcodeLandingService.java`, `QrcodeLandingController.java`
- Test: `QrcodeLocationServiceTest.java`

**Interfaces:**
- Produces: `report(QrcodeLocationReportBody body, String ip, String userAgent)`、`hasRecentSuccess(String tenantId, Long codeId, Long cycleId, Long bindId, LocalDateTime now)`。
- Endpoint: `POST /fawrs/qrcode/location/report`，匿名白名单仅放行该路径。

- [ ] 测试合法 `AUTHORIZED` 上报：验签、限流、租户/周期/绑定派生、坐标三位小数、IP/UA 截断和记录插入。
- [ ] 测试非法签名不插入；`DENIED` 不保存坐标；非法经纬度拒绝；`DISABLED` 不收集。
- [ ] 实现上报服务和 Redis 码/IP 双维度限流。
- [ ] 领奖页展示用途与隐私提示；按策略自动尝试一次，`REQUIRED` 在成功上报前禁用领取按钮，失败可手动重试。
- [ ] `LandingModel` 携带策略、`c/s/token/uid` 和近期成功状态；所有 `with*` 方法保留这些字段。

### Task 3: Payment Gate and Retention

**Files:**
- Modify: `QrcodeClaimOrderService.java`
- Create: `QrcodeLocationRetentionJob.java`
- Modify: `QrcodeLocationService.java`
- Test: `QrcodeLocationServiceTest.java`

**Interfaces:**
- Produces: `assertClaimAllowed(QrcodeActivity activity, QrcodeUniqueCode code, QrcodeCodeCycle cycle, Long bindId, LocalDateTime now)`、`purgeExpired(LocalDateTime cutoff)`。

- [ ] 测试 `REQUIRED` 无记录、其他绑定、其他周期、超过 30 分钟均拒绝；同码同周期同绑定的近期 `AUTHORIZED` 通过；`BEST_EFFORT/DISABLED` 直接通过。
- [ ] 在 `doCreateOrder` 中，先保留现有 inflight 幂等返回，再校验活动时间窗和定位，之后才占用奖品/预算。
- [ ] 增加每日清理任务，`TenantHelper.ignore` 下删除 `create_time < now-180d` 的记录。

### Task 4: Admin Activity Setting and Code-Detail Audit

**Files:**
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Modify: `QrcodeCodeDetailView.java`, `QrcodeRecordService.java`, `admin/src/api/fawrs/qrcodeRecord.ts`, `CodeDetailDrawer.vue`

- [ ] 活动表单增加“顾客定位”单选项：不采集、尽力采集（默认）、必须授权；说明拒绝后的领奖差异。
- [ ] 码详情返回最近 50 条定位记录，并展示状态、粗坐标/精度、失败原因、IP、时间和周期。
- [ ] 坐标为 `null` 时显示 `-`，不得把拒绝或超时显示为已定位。
- [ ] 运行 `npx vue-tsc --noEmit`，只允许项目既有错误；运行 `npm run build:prod`。

### Task 5: Full Verification and Deployment Assets

- [ ] 运行 `fawrs-business` 全量测试和既有扫码/退货/佣金定向测试。
- [ ] 运行 `git diff --check`，检查无密钥、无构建产物、无误加既有未跟踪文档。
- [ ] 重新生成并验证 `fawrs-oem-seed.sql`，确认包含 V39 表和活动列。
- [ ] 创建 `deploy/V39-DEPLOY.md`，写明预检、迁移、后端/Admin 发布、顾客 H5 无需单独构建及微信 HTTPS 定位要求。
- [ ] 汇报测试证据、既有全反应堆环境失败和部署顺序。

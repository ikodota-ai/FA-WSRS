# 企微成员与店员集中映射实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在企微配置页完成成员同步、店员绑定、全局接待池选择和员工固定二维码生成，同时保证数据范围、防重复绑定和领奖运行时兼容性。

**Architecture:** 新增独立的 `SalespersonWecomService` 统一处理绑定、解绑、查重和二维码失效；`WeworkStaffMappingService` 负责企微同步、候选店员视图和固定码生成；现有 `WeworkConfigController` 增加接口，Admin 新增一个映射面板组件。不增加表、字段、菜单或权限。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、Redisson、JUnit 5 + Mockito、Vue 3 + TypeScript + Element Plus、Vite。

## Global Constraints

- 不执行任何 SQL，不修改菜单、租户套餐或角色权限；沿用 `fawrs:wework:config` 与 `fawrs:store:list`。
- 所有店员写操作必须重新校验当前租户、门店归属和 `UserScopeService` 数据范围。
- 同一租户内一个企微 `userid` 只能绑定一个店员；跨租户允许重复。
- 更换或清空 `userid` 时必须清除旧 `wecom_qr_url`；MyBatis-Plus 更新 null 必须使用 `LambdaUpdateWrapper.set(...)`，不能依赖 `updateById`。
- 企微同步是只读操作；同步失败不得清空全局接待池或员工映射。
- 不记录、不回显 `corpSecret`、`access_token`、EncodingAESKey、私钥或证书密码。
- 不操作租户 `952446` / `baotuxiong` 的正式商品、溯源码、领取或支付数据。
- 未经用户明确要求，不执行 `git commit`、`git push` 或创建分支；保留工作区已有未提交的部署热修。
- 后端定向测试命令：

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am \
  -DskipTests=false \
  -Dtest=<TestClass> \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

- 前端命令前先设置 Node 22：

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npm run build:prod
```

---

### Task 1: 统一店员企微绑定、防重与二维码失效

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/service/WecomTenantLock.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/service/SalespersonWecomService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/service/SalespersonService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/SalespersonController.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/org/service/SalespersonWecomServiceTest.java`

**Interfaces:**
- Produces:

```java
Salesperson requireBelonging(String tenantId, Long salespersonId, Long storeId);
void bindUserid(String tenantId, Long salespersonId, Long storeId,
                String userid, UserScope scope);
void updateManualProfile(String tenantId, Long salespersonId, Long storeId,
                         String userid, String qrUrl, UserScope scope);
void updateQrUrl(String tenantId, Long salespersonId, Long storeId, String qrUrl);
```

- `WecomTenantLock` produces `<T> T runLocked(String tenantId, Supplier<T> action)`。

- [ ] **Step 1: 写失败测试**

创建 `SalespersonWecomServiceTest`，使用 `@ExtendWith(MockitoExtension.class)`。Mock `SalespersonMapper`、`StoreMapper`、`MerchantMapper`、`WecomTenantLock`；在 `@BeforeEach` 让锁直接执行 `action.get()`，并构造：

```java
private static final String TENANT = "952446";
private static final Long STORE_ID = 10L;
private static final Long MERCHANT_ID = 20L;

private Salesperson staff(Long id, String userid, String qrUrl) {
    Salesperson row = new Salesperson();
    row.setId(id);
    row.setTenantId(TENANT);
    row.setStoreId(STORE_ID);
    row.setName("店员" + id);
    row.setWecomUserid(userid);
    row.setWecomQrUrl(qrUrl);
    return row;
}
```

`WeworkStaffMappingServiceTest` 另提供门店构造函数：

```java
private Store store(Long id, Long merchantId) {
    Store store = new Store();
    store.setId(id);
    store.setTenantId(TENANT);
    store.setMerchantId(merchantId);
    store.setName("测试门店");
    return store;
}
```

第一个测试验证其他店员占用时拒绝：

```java
@Test
void rejectsUseridOccupiedByAnotherSalesperson() {
    Salesperson current = staff(1L, "old", "https://old-qr");
    Salesperson occupier = staff(2L, "zhangsan", null);
    when(salespersonMapper.selectById(1L)).thenReturn(current);
    when(salespersonMapper.selectOne(any())).thenReturn(occupier);

    ServiceException error = assertThrows(ServiceException.class,
        () -> service.bindUserid(TENANT, 1L, STORE_ID, "zhangsan", UserScope.unrestricted()));

    assertTrue(error.getMessage().contains("已绑定其他店员"));
    verify(salespersonMapper, never()).update(any(), any());
}
```

第二个测试验证换绑会写入 `wecom_qr_url=null`：

```java
@Test
void rebindingClearsOldQrWithNullAwareUpdateWrapper() {
    Salesperson current = staff(1L, "old", "https://old-qr");
    when(salespersonMapper.selectById(1L)).thenReturn(current);
    when(salespersonMapper.selectOne(any())).thenReturn(null);

    service.bindUserid(TENANT, 1L, STORE_ID, "new", UserScope.unrestricted());

    ArgumentCaptor<LambdaUpdateWrapper<Salesperson>> captor =
        ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
    verify(salespersonMapper).update(isNull(), captor.capture());
    String sqlSet = captor.getValue().getSqlSet();
    assertTrue(sqlSet.contains("wecom_userid"));
    assertTrue(sqlSet.contains("wecom_qr_url=null"), sqlSet);
}
```

第三个测试验证手工资料在 `userid` 改变且仍提交旧二维码时清除旧码，但提交新 URL 时保留新值。第四个测试验证 `tenantId` 或 `storeId` 不匹配时拒绝。

- [ ] **Step 2: 运行测试并确认失败**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am -DskipTests=false \
  -Dtest=SalespersonWecomServiceTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败，提示 `SalespersonWecomService` 或 `WecomTenantLock` 不存在。

- [ ] **Step 3: 实现租户锁**

```java
package org.dromara.fawrs.org.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.redis.utils.RedisUtils;
import org.redisson.api.RLock;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class WecomTenantLock {

    public <T> T runLocked(String tenantId, Supplier<T> action) {
        RLock lock = RedisUtils.getClient().getLock(
            "global:fawrs:wework:staff-bind:" + tenantId);
        boolean locked = false;
        try {
            locked = lock.tryLock(3, 10, TimeUnit.SECONDS);
            if (!locked) {
                throw new ServiceException("企微成员配置正在保存，请稍后重试");
            }
            return action.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("保存企微成员映射被中断，请重试");
        } finally {
            if (locked && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
```

- [ ] **Step 4: 实现统一绑定服务**

`requireBelonging` 必须同时比较 `tenantId`、`storeId`：

```java
public Salesperson requireBelonging(String tenantId, Long salespersonId, Long storeId) {
    Salesperson staff = salespersonMapper.selectById(salespersonId);
    if (staff == null
        || !Objects.equals(tenantId, staff.getTenantId())
        || !Objects.equals(storeId, staff.getStoreId())) {
        throw new ServiceException("店员不存在或不属于当前门店");
    }
    return staff;
}
```

`bindUserid` 先 `trimToNull` 并检查长度不超过 128，然后在锁内调用 `findOccupier`。查询条件必须包含当前租户、非空 `wecomUserid`、目标值和 `id != current.id`，并 `last("limit 1")`。发现占用时抛出：

```java
throw new ServiceException(conflictMessage(occupier, scope));
```

`conflictMessage` 只在 `scope.storeVisible(store.getMerchantId(), store.getId())` 时拼接“商家 / 门店 / 店员姓名”；不可见时仅返回“该企微成员已绑定其他店员，请先解绑”。

更新统一使用：

```java
LambdaUpdateWrapper<Salesperson> update = Wrappers.lambdaUpdate(Salesperson.class)
    .eq(Salesperson::getId, staff.getId())
    .eq(Salesperson::getTenantId, tenantId)
    .eq(Salesperson::getStoreId, storeId)
    .set(Salesperson::getWecomUserid, userid)
    .set(Salesperson::getWecomQrUrl, qrUrl)
    .set(Salesperson::getUpdateTime, LocalDateTime.now());
salespersonMapper.update(null, update);
```

`bindUserid` 的 `qrUrl` 规则为：新旧 `userid` 相同则保留原 `wecomQrUrl`；不同则传 `null`。`updateManualProfile` 在 `userid` 改变且提交的 `qrUrl` 与数据库旧值相等时传 `null`，否则保存提交的新 URL；`userid` 未改变时允许更新 QR。

从 `SalespersonService` 删除旧 `updateWecomProfile`，避免存在两套更新规则。把 `SalespersonController.checkStoreVisible` 的返回值从 `void` 改为 `UserScope`，末尾 `return scope;`，其余调用方忽略返回值即可。`updateProfile` 注入 `SalespersonWecomService` 后调用：

```java
UserScope scope = checkStoreVisible(storeId);
wecomService.updateManualProfile(LoginHelper.getTenantId(), id, storeId,
    body.get("wecomUserId"), body.get("wecomQrUrl"), scope);
```

- [ ] **Step 5: 运行测试并确认通过**

运行 Step 2 的同一命令，Expected: `Tests run: 4, Failures: 0, Errors: 0`。再编译业务模块：

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am -DskipTests compile
```

Expected: `BUILD SUCCESS`。

---

### Task 2: 企微成员同步、店员视图和固定二维码接口

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/WeworkApiClient.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/WeworkStaffModels.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/WeworkStaffMappingService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/controller/WeworkConfigController.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/qrcode/service/WeworkStaffMappingServiceTest.java`

**Interfaces:**

```java
// WeworkApiClient
List<String> listFollowUsers(TenantWeworkConfig config);
WeworkUserDetail getUserDetail(TenantWeworkConfig config, String userid);
JSONObject addFixedContactWay(TenantWeworkConfig config, String userid);
record WeworkUserDetail(String userid, String name, String avatar) {}

// WeworkStaffMappingService
SyncResult syncMembers(String tenantId, UserScope scope);
List<StaffView> listStaff(String tenantId, UserScope scope,
                          String keyword, Long merchantId, Long storeId, boolean unboundOnly);
void bind(String tenantId, UserScope scope, Long salespersonId, String userid);
QrView generateQr(String tenantId, UserScope scope, Long salespersonId, boolean forceRefresh);
```

- [ ] **Step 1: 写同步与权限测试**

创建 `WeworkStaffMappingServiceTest`，Mock `TenantWeworkConfigService`、`WeworkApiClient`、`SalespersonWecomService`、`SalespersonMapper`、`StoreMapper`、`MerchantMapper`。`UserScopeService` 使用 `new UserScopeService(null, null, null, null)`，确保 `checkStoreVisible` 真正执行，而不是被 Mock 成空操作。

构造一个商家、一个门店和两个同名店员，其中一个已绑定。测试 `syncMembers`：

- `listFollowUsers` 返回 `["zhangsan", "lisi"]`。
- `getUserDetail(zhangsan)` 返回姓名“张三”；`getUserDetail(lisi)` 抛出 `ServiceException`。
- `storeMapper.selectList(any())` 返回当前门店。
- `salespersonMapper.selectList(any())` 第一次返回店员列表；重复绑定统计也使用该列表。
- 断言两个成员均返回；`lisi.detailAvailable=false`；`detailFailureCount=1`。
- 断言同名唯一推荐只指向未绑定且同名的店员；已绑定店员不会被自动改绑。

再写三个测试：

```java
@Test
void generateQrRejectsStoreOutsideCurrentScope() {
    Salesperson staff = staff(1L, "zhangsan", null);
    Store store = store(STORE_ID, MERCHANT_ID);
    when(salespersonMapper.selectById(1L)).thenReturn(staff);
    when(storeMapper.selectById(STORE_ID)).thenReturn(store);
    UserScope limited = UserScope.of(Set.of(), Set.of(999L), Set.of(88L));

    ServiceException error = assertThrows(ServiceException.class,
        () -> service.generateQr(TENANT, limited, 1L, false));

    assertTrue(error.getMessage().contains("无权"));
    verifyNoInteractions(wecomApiClient);
}

@Test
void generateQrRequiresWecomUserid() {
    Salesperson staff = staff(1L, null, null);
    when(salespersonMapper.selectById(1L)).thenReturn(staff);
    when(storeMapper.selectById(STORE_ID)).thenReturn(store(STORE_ID, MERCHANT_ID));

    ServiceException error = assertThrows(ServiceException.class,
        () -> service.generateQr(TENANT, UserScope.unrestricted(), 1L, false));

    assertTrue(error.getMessage().contains("企微成员"));
    verifyNoInteractions(wecomApiClient);
}

@Test
void existingQrIsReusedWithoutCallingWecom() {
    Salesperson staff = staff(1L, "zhangsan", "https://old-qr");
    when(salespersonMapper.selectById(1L)).thenReturn(staff);
    when(storeMapper.selectById(STORE_ID)).thenReturn(store(STORE_ID, MERCHANT_ID));

    var result = service.generateQr(TENANT, UserScope.unrestricted(), 1L, false);

    assertEquals("https://old-qr", result.qrUrl());
    verifyNoInteractions(wecomApiClient);
}
```

强制刷新测试再 mock 当前配置和企微响应：

```java
when(configService.getByTenant(TENANT)).thenReturn(new TenantWeworkConfig());
when(wecomApiClient.addFixedContactWay(any(), eq("zhangsan")))
    .thenReturn(JSONUtil.createObj().set("qr_code", "https://new-qr"));
```

断言返回 `https://new-qr` 且调用 `wecomService.updateQrUrl(...)`。

- [ ] **Step 2: 运行并确认失败**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am -DskipTests=false \
  -Dtest=WeworkStaffMappingServiceTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败，提示 `WeworkStaffMappingService` 不存在。

- [ ] **Step 3: 扩展企微 API**

`listFollowUsers` 使用 `getWithToken(config, "/cgi-bin/externalcontact/get_follow_user_list")`，读取 `follow_user` JSON 数组并去重、过滤空值。

`getUserDetail` 使用：

```java
String path = "/cgi-bin/user/get?userid="
    + URLEncoder.encode(userid, StandardCharsets.UTF_8);
JSONObject json = getWithToken(config, path);
return new WeworkUserDetail(userid, json.getStr("name"), json.getStr("avatar"));
```

`addFixedContactWay` 单独构造请求，不修改现有临时码方法：

```java
Map<String, Object> body = new LinkedHashMap<>();
body.put("type", 2);
body.put("scene", 2);
body.put("is_temp", false);
body.put("user", List.of(userid));
body.put("remark", "员工领奖联系码");
body.put("skip_verify", true);
return postWithToken(config, "/cgi-bin/externalcontact/add_contact_way", body);
```

- [ ] **Step 4: 定义响应模型**

在 `WeworkStaffModels` 中定义 public records，字段与前端保持一致：

```java
public record MemberView(
    String userid, String name, String avatar, boolean detailAvailable,
    Long boundSalespersonId, String boundSalespersonName,
    Long suggestedSalespersonId, String suggestedSalespersonName,
    String suggestionReason, boolean bindingDuplicate) {}

public record SyncResult(
    LocalDateTime syncedAt, int detailFailureCount, List<MemberView> members) {}

public record StaffView(
    Long salespersonId, String staffName, Long storeId, String storeName,
    Long merchantId, String merchantName, String status,
    String wecomUserid, String wecomQrUrl, boolean bindingDuplicate) {}

public record BindBody(String wecomUserid) {}
public record QrBody(Boolean forceRefresh) {}
public record QrView(Long salespersonId, String wecomUserid, String qrUrl) {}
```

- [ ] **Step 5: 实现店员查询和同步**

`listStaff` 先查当前租户门店。查询条件包含 `tenantId`、可选 `merchantId/storeId`，并调用：

```java
userScopeService.applyStoreQuery(
    storeWrapper, Store::getMerchantId, Store::getId, scope);
```

若可见门店为空，直接返回 `List.of()`。再按 `tenantId + storeId IN visibleStoreIds` 查询店员，批量查询商家并构造 `StaffView`。

关键字在完成商家/门店名称组装后进行规范化小写匹配，覆盖店员姓名、门店名、商家名和 `wecomUserid`；`unboundOnly=true` 时只保留空白 `wecomUserid`。重复标记通过当前租户全部非空绑定的 `userid` 分组计数生成，避免只检查当前页造成漏判。

`syncMembers` 调用 `listFollowUsers` 后逐个 `getUserDetail`。单个异常时将 `detailAvailable=false`、`name=null`，累计 `detailFailureCount`，不向外抛出该单个异常。使用 `listStaff` 的结果建立 `userid -> StaffView` 和 `name -> 未绑定同名店员列表`；只有同名候选恰好一个时设置 `suggestedSalespersonId` 和 `UNIQUE_NAME`，绝不更新数据库。

- [ ] **Step 6: 实现绑定和二维码**

`bind` 先按 `tenantId + salespersonId` 读取店员，再读取门店并执行：

```java
userScopeService.checkStoreVisible(scope, store.getMerchantId(), store.getId());
wecomService.bindUserid(tenantId, salespersonId, staff.getStoreId(), userid, scope);
```

`generateQr` 使用相同的可见性校验。已有 `wecomQrUrl` 且 `forceRefresh=false` 时直接返回；否则要求 `wecomUserid` 非空，读取当前租户配置并调用 `addFixedContactWay`。响应缺少 `qr_code` 时抛出“企业微信未返回可用的联系我二维码”，成功后调用：

```java
wecomService.updateQrUrl(tenantId, salespersonId, staff.getStoreId(), qrUrl);
```

不得在 API 失败时清空旧 URL。

- [ ] **Step 7: 增加 Controller 路由**

在 `WeworkConfigController` 注入 `WeworkStaffMappingService`，所有方法使用 `LoginHelper.getTenantId()` 和 `userScopeService.current()`；因此还要注入 `UserScopeService`：

```java
@PostMapping("/members/sync")
public R<SyncResult> syncMembers() {
    UserScope scope = userScopeService.current();
    return R.ok(staffMappingService.syncMembers(LoginHelper.getTenantId(), scope));
}

@GetMapping("/staff")
public R<List<StaffView>> staff(
    @RequestParam(required = false) String keyword,
    @RequestParam(required = false) Long merchantId,
    @RequestParam(required = false) Long storeId,
    @RequestParam(defaultValue = "false") boolean unboundOnly) {
    return R.ok(staffMappingService.listStaff(LoginHelper.getTenantId(),
        userScopeService.current(), keyword, merchantId, storeId, unboundOnly));
}

@PutMapping("/staff/{salespersonId}/wecom")
public R<Void> bindStaff(@PathVariable Long salespersonId,
                         @RequestBody(required = false) BindBody body) {
    staffMappingService.bind(LoginHelper.getTenantId(), userScopeService.current(),
        salespersonId, body == null ? null : body.wecomUserid());
    return R.ok();
}

@PostMapping("/staff/{salespersonId}/qrcode")
public R<QrView> staffQr(@PathVariable Long salespersonId,
                         @RequestBody(required = false) QrBody body) {
    boolean forceRefresh = body != null && Boolean.TRUE.equals(body.forceRefresh());
    return R.ok(staffMappingService.generateQr(LoginHelper.getTenantId(),
        userScopeService.current(), salespersonId, forceRefresh));
}
```

使用 `import static org.dromara.fawrs.qrcode.dto.WeworkStaffModels.*;` 引入响应 record，避免与 Controller 内部类重名。

- [ ] **Step 8: 运行测试和编译**

运行 Step 2 命令，Expected: 全部通过；随后执行：

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am -DskipTests compile
```

Expected: `BUILD SUCCESS`。

---

### Task 3: 修正“全局接待池为空但员工已绑定”的运行时拦截

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeContactWayService.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/qrcode/service/QrcodeContactWayReadinessTest.java`

**Interfaces:**
- Produces package-private static 方法：

```java
static void ensureContactChannelReady(
    TenantWeworkConfigService configService,
    TenantWeworkConfig config,
    Salesperson claimOwner)
```

- [ ] **Step 1: 写失败测试**

```java
@ExtendWith(MockitoExtension.class)
class QrcodeContactWayReadinessTest {
    @Mock TenantWeworkConfigService configService;

    @Test
    void boundOwnerDoesNotRequireGlobalContactUserids() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setContactUserids(null);
        when(configService.msgReady(config)).thenReturn(true);
        Salesperson owner = new Salesperson();
        owner.setWecomUserid("zhangsan");

        assertDoesNotThrow(() -> QrcodeContactWayService
            .ensureContactChannelReady(configService, config, owner));
    }

    @Test
    void noOwnerRequiresGlobalContactUserids() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setContactUserids(" ");
        when(configService.msgReady(config)).thenReturn(true);

        ServiceException error = assertThrows(ServiceException.class, () ->
            QrcodeContactWayService.ensureContactChannelReady(configService, config, null));
        assertTrue(error.getMessage().contains("接待成员"));
    }

    @Test
    void missingBaseMessagingConfigStillBlocksBothModes() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        when(configService.msgReady(config)).thenReturn(false);

        assertThrows(ServiceException.class, () -> QrcodeContactWayService
            .ensureContactChannelReady(configService, config, null));
    }
}
```

- [ ] **Step 2: 确认失败**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am -DskipTests=false \
  -Dtest=QrcodeContactWayReadinessTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败，提示找不到 `ensureContactChannelReady`。

- [ ] **Step 3: 最小实现并调整调用顺序**

```java
static void ensureContactChannelReady(
    TenantWeworkConfigService configService,
    TenantWeworkConfig config,
    Salesperson claimOwner) {
    if (!configService.msgReady(config)) {
        throw new ServiceException("企业微信基础应用或回调配置尚未完整");
    }
    if (claimOwner == null && StringUtils.isBlank(config.getContactUserids())) {
        throw new ServiceException("未配置全局接待成员，请选择企微成员");
    }
}
```

在 `createOrReuse` 中删除 owner 查询前的 `contactReady` 拦截；完成 `claimOwner` 查询和校验后调用 `ensureContactChannelReady(configService, config, claimOwner)`。临时码复用、`state`、意向记录和异常删除逻辑保持不变。

- [ ] **Step 4: 运行测试**

运行 Step 2 命令，Expected: `Tests run: 3, Failures: 0, Errors: 0`。

---

### Task 4: Admin 集中映射面板与门店弹窗提示

**Files:**
- Modify: `admin/src/api/fawrs/weworkConfig.ts`
- Create: `admin/src/views/fawrs/wework/components/WeworkStaffMapping.vue`
- Modify: `admin/src/views/fawrs/wework/config.vue`
- Modify: `admin/src/views/fawrs/store/index.vue`

**Interfaces:**

```ts
syncWeworkMembers(): AxiosPromise<WeworkSyncResult>
listWeworkStaff(params: WeworkStaffQuery): AxiosPromise<WeworkStaff[]>
bindWeworkStaff(salespersonId: number, wecomUserid: string): AxiosPromise<void>
generateWeworkStaffQrcode(salespersonId: number, forceRefresh: boolean): AxiosPromise<WeworkQrView>
```

- [ ] **Step 1: 增加 API 类型和函数**

在 `weworkConfig.ts` 增加与后端 record 完全一致的字段，并实现：

```ts
export function syncWeworkMembers() {
  return request({ url: '/fawrs/wework-config/members/sync', method: 'post' });
}

export function listWeworkStaff(params: {
  keyword?: string; merchantId?: number; storeId?: number; unboundOnly?: boolean;
}) {
  return request({ url: '/fawrs/wework-config/staff', method: 'get', params });
}

export function bindWeworkStaff(salespersonId: number, wecomUserid: string) {
  return request({
    url: `/fawrs/wework-config/staff/${salespersonId}/wecom`,
    method: 'put',
    data: { wecomUserid }
  });
}

export function generateWeworkStaffQrcode(salespersonId: number, forceRefresh = false) {
  return request({
    url: `/fawrs/wework-config/staff/${salespersonId}/qrcode`,
    method: 'post',
    data: { forceRefresh }
  });
}
```

- [ ] **Step 2: 创建映射组件**

`WeworkStaffMapping.vue` 使用 `<script setup lang="ts">`，维护：

```ts
const emit = defineEmits<{
  (event: 'members-synced', members: WeworkMember[]): void;
}>();

const staff = ref<WeworkStaff[]>([]);
const members = ref<WeworkMember[]>([]);
const keyword = ref('');
const unboundOnly = ref(false);
const syncing = ref(false);
const loading = ref(false);
const savingId = ref<number>();
const qrLoadingId = ref<number>();
const bindDialog = reactive({
  visible: false,
  salespersonId: 0,
  staffName: '',
  wecomUserid: '',
  recommendedHint: ''
});
```

页面加载时调用 `loadStaff()`；“同步成员”调用 `syncWeworkMembers()`，把 `res.data.members` 赋给 `members`，展示 `syncedAt` 和 `detailFailureCount`，执行 `emit('members-synced', members.value)`，然后重新加载店员。同步异常由现有请求拦截器提示，不 emit、不修改父表单；同步成功才替换成员候选。

表格列固定为：商家、门店、店员、企微成员、状态、专属二维码、操作。绑定弹窗使用 `el-select`，`filterable`、`allow-create`、`default-first-option`，选项显示“企微姓名（userid）”；允许手工输入已确认的 `userid`。若某成员存在 `suggestedSalespersonId === 当前店员 ID`，显示“推荐：同名企微成员，需确认后保存”，但不自动调用保存。

保存绑定时调用：

```ts
await bindWeworkStaff(bindDialog.salespersonId, bindDialog.wecomUserid.trim());
ElMessage.success('企微成员映射已保存，旧专属二维码已按规则处理');
bindDialog.visible = false;
await loadStaff();
```

解绑时先 `ElMessageBox.confirm`，再以空字符串调用同一接口。生成二维码调用 `generateWeworkStaffQrcode(id, false)`；已有二维码时提供“查看二维码”和“重新生成”，重新生成必须确认。二维码预览使用 `el-image`，不把 URL 写入日志。

组件内商家和门店筛选项可先只提供关键字输入与“仅看未绑定”开关；后端已支持 `merchantId/storeId`，但首版页面不新增商家/门店远程选择器，避免重复实现一套数据加载。关键字同时匹配商家、门店、姓名和 `userid`。

- [ ] **Step 3: 接入配置页并调整文案**

在 `config.vue` 导入组件：

```ts
import WeworkStaffMapping from './components/WeworkStaffMapping.vue';
```

在 contact 页签的全局接待成员 `el-form-item` 后插入：

```vue
<el-form-item label="店员成员映射">
  <WeworkStaffMapping />
</el-form-item>
```

将 `contactUserids` 的输入框改为多选：`members` 由映射组件内部持有，因此父页面仍保留逗号字符串，并使用可创建选项的 `el-select`：

```vue
<el-select
  v-model="contactUseridList"
  multiple
  filterable
  allow-create
  default-first-option
  placeholder="选择或输入企微成员 userid"
  style="width: 100%"
>
  <el-option v-for="userid in contactUseridOptions" :key="userid" :label="userid" :value="userid" />
</el-select>
```

新增 computed：读取 `form.contactUserids` 时按中英文逗号拆分；写入时用英文逗号 join。`contactUseridOptions` 初始包含已保存值，同步后的成员由映射组件通过 `emit('members-synced', members)` 传给父页面并合并；同步失败不修改选项和已保存值。

```ts
const contactUseridOptions = ref<string[]>([]);
const contactUseridList = computed<string[]>({
  get: () => form.contactUserids.split(/[,，]/).map((item) => item.trim()).filter(Boolean),
  set: (values) => { form.contactUserids = [...new Set(values.map((item) => item.trim()).filter(Boolean))].join(','); }
});

function mergeContactUseridOptions(userids: string[]) {
  contactUseridOptions.value = [...new Set([...contactUseridOptions.value, ...userids])];
}
```

`load()` 完成后执行 `mergeContactUseridOptions(contactUseridList.value)`；模板中 `@members-synced="mergeContactUseridOptions($event.map((member) => member.userid))"`。

将原 `contactConfigId/contactQrUrl` 两个表单项放入默认折叠的 `el-collapse`，标题为“历史/高级固定联系我配置”。从 `missingContactText` 中移除 `contactUserids`，并把顶部提示改为：

```text
基础通信：就绪/未就绪；全局接待池：已配置/未配置（仅影响无明确归属员工的场景）
```

“保存客户联系配置”仍保存全局池和历史字段，不负责保存员工映射；映射组件各操作即时保存。

- [ ] **Step 4: 调整门店店员弹窗**

`profileDialog` 增加 `originalWecomUserId`。打开时记录原始值；为 `wecomUserId` 输入框增加 `@change="handleWecomUseridChange"`：

```ts
function handleWecomUseridChange() {
  const next = profileDialog.wecomUserId.trim();
  if (next !== profileDialog.originalWecomUserId && profileDialog.wecomQrUrl) {
    profileDialog.wecomQrUrl = '';
    ElMessage.info('企微成员已变更，原专属二维码已清除，请重新生成或填写新二维码');
  }
}
```

在弹窗提示中补充：推荐到「企微凭证 → 客户联系与加微意图」同步选择成员；手工保存仍受租户内重复绑定校验。

- [ ] **Step 5: 前端类型检查与生产构建**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npx vue-tsc --noEmit
npm run build:prod
```

Expected: 类型检查无新增错误，构建生成 `dist/index.html` 和 `dist/assets/`。若仓库已有与本次无关的历史类型错误，记录错误并确认本次文件无新增错误，再以 `npm run build:prod` 成功作为交付门槛。

---

### Task 5: 全量回归、打包与真实企微验收说明

**Files:**
- Modify only if verification finds a defect: 上述任务涉及文件。
- Create: `deploy/out/fawrs-wework-staff-mapping-<date>.tar.gz`（仅在用户要求打包时生成）。

- [ ] **Step 1: 运行相关后端测试集合**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -am -DskipTests=false \
  -Dtest=SalespersonWecomServiceTest,WeworkStaffMappingServiceTest,QrcodeContactWayReadinessTest,SaleReportContextResolverTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 所有指定测试通过。

- [ ] **Step 2: 打包后端和 Admin**

```bash
cd server
mvn -pl ruoyi-admin -am -DskipTests package

cd ../admin
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
npm run build:prod
```

Expected: 生成 `server/ruoyi-admin/target/ruoyi-admin.jar` 与 `admin/dist/`。不要把 `target/`、`node_modules/` 或本地密钥加入 Git。

- [ ] **Step 3: 代码差异自查**

```bash
cd /Users/mac/dev/FA-WSRS
git diff --check
git status --short
git diff --stat
```

逐项确认：没有 SQL、没有菜单变更、没有无关部署热修被覆盖、没有正式租户数据修改脚本。

- [ ] **Step 4: 交付真实企微验收清单**

向用户明确以下项目必须在生产企业微信中验证，Mock 或单元测试不能替代：

1. `get_follow_user_list` 能返回成员；`user/get` 失败时仍显示 `userid`。
2. 重复绑定被拒绝，受限子账号不能通过直接传 ID 操作其他门店。
3. 固定码 `is_temp=false` 生成成功，微信扫码能添加正确员工。
4. 全局池为空但归属员工已绑定时，动态码仍可创建。
5. 顾客添加员工后的回调、`follow_user` 校验、欢迎语和原领奖链路无回归。
6. 本次只更新后端 JAR 和 Admin `dist`，无需执行 SQL、更新 H5/小程序或修改 Nginx。

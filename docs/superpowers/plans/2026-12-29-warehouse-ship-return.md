# 企业仓库发货扫码与退货收货 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让企业子账号在小程序/H5 管理多个仓库，完成溯源码扫码暂存、确认发货、扫码退货，并保证商家为空时销售、权限、周期、报表和审计链路自洽。

**Architecture:** 仓库复用 `store` 表和 `user_store_scope`，以 `org_type=WAREHOUSE` 区分；仓库人员复用 `sys_user`、角色菜单和数据范围。新增独立 `/store-api/warehouse/**` 应用服务，内部复用 `SaleService`、`SaleReturnService`、`QrcodeReportService` 与现有周期状态机，不新造第二套销售/退货状态。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、Sa-Token、MySQL 5.7、Vue 3 + Element Plus、uni-app + TypeScript、JUnit 5/Mockito、Vitest。

## Global Constraints

- 严格按 `docs/superpowers/specs/2026-12-29-warehouse-ship-return-design.md` 实施；不连接商城订单或退款数据库。
- 不修改 V1–V40 已执行迁移；新迁移只能是 `V41__warehouse_ship_return.sql`，且兼容 MySQL 5.7。
- 不把仓库写入 `salesperson`，不设置 `claim_salesperson_id`，不产生 FA 店员佣金。
- 仓库只能退本仓库发出的 `WAREHOUSE` 原销售单；支付处理中、结果未知和非当前周期继续禁止退货。
- 所有金额继续使用 `BigDecimal`，支付金额使用整数分；不得把用户传入的操作人、仓库、商家或归属店员当作可信身份。
- 后端测试使用 `@Tag("dev")`；先跑定向测试，再跑 `fawrs-business` 全量。`ruoyi-admin` 历史全量存在已知失败，不能把它宣称为全绿。
- 使用本机 JDK 17：`export JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home"`；Node 22：`export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"`。
- 除非用户明确要求，不执行 `git commit`、`git push`、生产 SQL、部署或删除工作区未跟踪的支付接口 PDF。
- 只暂存本计划列出的文件；不提交 `docs/贝来米支付接口文档-261209.pdf`。

---

## File Structure

| 责任 | 文件 |
|---|---|
| V41 结构、菜单、默认角色 | `server/script/sql/fawrs/V41__warehouse_ship_return.sql` |
| 上线前结构预检 | `deploy/warehouse-v41-preflight.sql` |
| 仓库实体与渠道字段 | `org/domain/Store.java`、`sales/domain/SaleOrder.java`、`sales/domain/SaleReturnOrder.java` |
| 企业员工登录 | `identity/StoreIdentities.java`、`identity/StoreLoginUser.java`、`identity/service/StoreAuthService.java`、`identity/dto/StoreLoginBody.java` |
| 仓库访问与 CRUD | `org/service/WarehouseAccessService.java`、`org/service/WarehouseService.java`、`org/controller/WarehouseController.java` |
| 仓库手机接口 | `sales/controller/StoreWarehouseController.java`、`sales/service/WarehouseShipService.java`、`sales/service/WarehouseReturnService.java`、`sales/service/WarehouseCodeInputParser.java` |
| 销售/退货复用改造 | `sales/service/SaleReportContextResolver.java`、`sales/service/SaleService.java`、`sales/service/SaleSubmitOptions.java`、`sales/service/SaleReturnService.java`、`sales/dto/SaleReturnBody.java` |
| 领奖企微接待 | `qrcode/service/QrcodeStaffWecomService.java`、`qrcode/service/QrcodeStaffWecomPolicy.java`、`qrcode/service/QrcodeLandingService.java` |
| 管理端 | `admin/src/api/fawrs/warehouse.ts`、`admin/src/views/fawrs/warehouse/index.vue`、`admin/src/views/fawrs/subuser/index.vue`、销售/售后/报表页面与类型 |
| 小程序/H5 | `app/src/api/auth.ts`、`app/src/api/types.ts`、`app/src/api/warehouse.ts`、`app/src/store/user.ts`、`app/src/pages/login/index.vue`、`app/src/pages/index/index.vue`、`app/src/pages/warehouse/*.vue`、`app/src/pages.json` |
| 部署说明与种子 | `deploy/V41-DEPLOY.md`、重新生成的 `server/script/sql/fawrs/fawrs-oem-seed.sql` |

后端路径前缀均为 `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/`；测试路径前缀为 `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/`。

---

### Task 1: V41 数据结构、权限菜单和默认角色

**Files:**
- Create: `server/script/sql/fawrs/V41__warehouse_ship_return.sql`
- Create: `deploy/warehouse-v41-preflight.sql`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/TenantDefaultRoleService.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/platform/TenantDefaultRoleServiceWarehouseTest.java`

**Interfaces:**
- Produces: `Store.orgType`、`SaleOrder.businessChannel/reportOperatorType/reportOperatorId/reportOperatorName`、`SaleReturnOrder.operatorType/operatorId/operatorName`。
- Produces menu IDs `9017,901701,901702,901703,901704` 和角色 `warehouse`。

- [ ] **Step 1: 写预检脚本**

预检使用 `information_schema` 和 `sys_menu`，以下查询在未执行 V41 时应返回 0 行；已存在对象时停止并核对是否曾执行开发期 V41。

```sql
select 'store' as table_name, 'org_type' as object_name, column_name
from information_schema.columns
where table_schema = database() and table_name = 'store' and column_name = 'org_type'
union all
select 'sale_order', 'business_channel', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'business_channel'
union all
select 'sale_order', 'report_operator_type', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_operator_type'
union all
select 'sale_order', 'report_operator_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_operator_id'
union all
select 'sale_order', 'report_operator_name', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_operator_name'
union all
select 'sale_return_order', 'operator_type', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_return_order' and column_name = 'operator_type'
union all
select 'sale_return_order', 'operator_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_return_order' and column_name = 'operator_id'
union all
select 'sale_return_order', 'operator_name', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_return_order' and column_name = 'operator_name'
union all
select 'sys_menu', '9017', cast(menu_id as char) from sys_menu where menu_id = 9017
union all
select 'sys_menu', '901703', cast(menu_id as char) from sys_menu where menu_id = 901703
union all
select 'sys_menu', '901704', cast(menu_id as char) from sys_menu where menu_id = 901704;
```

- [ ] **Step 2: 写迁移结构和历史回填**

```sql
alter table store
    add column org_type varchar(16) not null default 'STORE'
        comment '组织类型(STORE门店/WAREHOUSE企业仓库)' after merchant_id,
    modify column merchant_id bigint null comment '所属商家id；仓库为空',
    modify column password varchar(100) null comment '门店登录密码；仓库为空',
    add key idx_store_org_type (tenant_id, org_type, status);

alter table sale_order
    add column business_channel varchar(16) not null default 'STORE'
        comment '业务渠道(STORE门店/WAREHOUSE仓库/MALL商城补报)' after source,
    add column report_operator_type varchar(20) null comment '上报操作人身份' after report_channel,
    add column report_operator_id bigint null comment '上报操作人ID' after report_operator_type,
    add column report_operator_name varchar(64) null comment '上报操作人姓名快照' after report_operator_id,
    modify column merchant_id bigint null comment '商家id；企业仓库单为空',
    add key idx_order_channel_date (tenant_id, business_channel, biz_date);

update sale_order
set business_channel = 'MALL'
where external_order_no is not null and external_order_no <> '';

alter table sale_return_order
    add column operator_type varchar(20) null comment '退货操作人身份' after reason,
    add column operator_id bigint null comment '退货操作人ID' after operator_type,
    add column operator_name varchar(64) null comment '退货操作人姓名快照' after operator_id;
```

- [ ] **Step 3: 写菜单和套餐授权**

五个菜单均使用 `insert ... select ... where not exists`。页面菜单：

```sql
insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 9017, '仓储管理', 9000, 17, 'warehouse', 'fawrs/warehouse/index', 1, 0,
       'C', '0', '0', 'fawrs:warehouse:list', 'house', 1, now(), '企业仓库与扫码作业权限'
from dual where not exists (select 1 from sys_menu where menu_id = 9017);
```

四个按钮使用父菜单 `9017`、类型 `F`、`path=''`、`component=null`、`icon='#'`，菜单名、ID、权限依次为：

```text
901701 新建仓库 fawrs:warehouse:add
901702 编辑仓库 fawrs:warehouse:edit
901703 手机发货扫码 fawrs:warehouse:ship
901704 手机退货收货 fawrs:warehouse:return
```

将五个 ID 追加到 `sys_tenant_package.package_id=900001`，每个 ID 都用 `find_in_set` 防重复。现有企业 `admin` 角色和 `ops` 角色补齐五项；`warehouse` 角色只补 `9000,9017,901703,901704`。授权插入使用 `not exists (select 1 from (select role_id,menu_id from sys_role_menu) x ...)`，避免 MySQL 1093 错误。

- [ ] **Step 4: 补齐存量和新开户默认角色**

存量 `warehouse` 角色使用 V24 的 `@rid` 递增方式，从 `924000000..924999999` 当前最大值开始；对每个 `tenant_id <> '000000'` 且不存在同 `role_key` 的企业插入：

```text
role_name=仓管
role_key=warehouse
role_sort=5
data_scope=5
menu_check_strictly=1
dept_check_strictly=1
status=0
remark=开户默认角色（V41）
```

在 `TenantDefaultRoleService.DEFAULT_ROLES` 增加第四项，并把仓储五项加入 `ops`：

```java
"warehouse", new Object[]{"仓管", "5", 5,
    List.of(9000L, 9017L, 901703L, 901704L)}
```

`Map.of` 改为 `Map.ofEntries`，避免后续继续增加默认角色时受键值对数量限制。

- [ ] **Step 5: 写并运行默认角色测试**

测试 mock `SysRoleMapper`、`SysRoleMenuMapper`，当 `warehouse` 不存在时调用 `seedDefaults("952446")`，捕获角色和菜单插入，断言：

```java
assertEquals("warehouse", role.getRoleKey());
assertEquals("5", role.getDataScope());
assertEquals(4, menuIds.size());
assertTrue(menuIds.containsAll(List.of(9000L, 9017L, 901703L, 901704L)));
```

第二次调用让 `selectCount` 返回 `1`，断言不再插入角色和菜单。

```bash
cd server && JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
  mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=TenantDefaultRoleServiceWarehouseTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。

- [ ] **Step 6: 在一次性 MySQL 5.7 库验证迁移**

先顺序执行 V1–V40，再执行 V41。验证：

```sql
select org_type, count(*) from store group by org_type;
select business_channel, count(*) from sale_order group by business_channel;
show columns from store like 'merchant_id';
show columns from sale_order like 'merchant_id';
```

Expected: 历史门店均为 `STORE`；历史商城补报单为 `MALL`，其余为 `STORE`；两个 `merchant_id` 的 `Null` 均为 `YES`。重复执行预检只提示对象已存在，不重复执行 V41。

---

### Task 2: 企业员工登录、权限和仓库数据范围

**Files:**
- Modify: `identity/StoreIdentities.java`
- Modify: `identity/StoreLoginUser.java`
- Modify: `identity/service/StoreAuthService.java`
- Modify: `identity/dto/StoreLoginBody.java`
- Modify: `scope/UserScopeService.java`
- Modify: `subuser/SubUserService.java`
- Create: `org/service/WarehouseAccessService.java`
- Test: `identity/EmployeeStoreAuthServiceTest.java`
- Test: `org/service/WarehouseAccessServiceTest.java`
- Test: `scope/UserScopeServiceWarehouseTest.java`

**Interfaces:**
- Produces: `StoreIdentities.EMPLOYEE = "employee"`。
- Produces: `WarehouseAccessService.requireWarehouse(StoreLoginUser user, Long warehouseId)`、`visibleWarehouses(Long userId)`、`canViewOrder(StoreLoginUser user, SaleOrder order)`、`requireOrderWarehouse(StoreLoginUser user, SaleOrder order, Long warehouseId)`。
- `StoreLoginUser.userId` 对员工保存 `sys_user.user_id`；`identity=employee`；`displayName=nickName`；`tenantId` 来自 `sys_user.tenant_id`。

- [ ] **Step 1: 写失败测试**

`EmployeeStoreAuthServiceTest` 覆盖：

1. 输入 `ck01@952446`，租户解析为 `952446`，BCrypt 匹配后返回 `identity=employee`、`userId=90123`、`displayName=仓库甲`，并带有 `fawrs:warehouse:ship`。
2. 停用用户抛出“账号已停用”。
3. 连续密码错误使用 `CacheConstants.PWD_ERR_CNT_KEY + username` 计数，达到配置次数后锁定；成功登录删除计数。
4. `StoreLoginUser.getUserType()` 为 `sys_user_employee`，保证 Sa-Token 的 `UserType.getUserType` 能识别为系统用户，同时 `getLoginId()` 不与门店身份冲突。

`WarehouseAccessServiceTest` 覆盖：

```java
UserScope restricted = UserScope.of(Set.of(20L), Set.of(31L), Set.of(20L));
assertDoesNotThrow(() -> access.requireWarehouse(user, 31L));
assertThrows(ServiceException.class, () -> access.requireWarehouse(user, 32L));
```

另一个测试使用 `merchantIds` 非空但 `storeIds` 不含仓库，断言不能访问；`all=true` 时可访问本企业启用仓库；跨租户、非 `WAREHOUSE`、停用仓库均拒绝。

- [ ] **Step 2: 运行测试并确认失败**

```bash
cd server && JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
  mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='EmployeeStoreAuthServiceTest,WarehouseAccessServiceTest,UserScopeServiceWarehouseTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败或断言失败，因为 `EMPLOYEE` 和 `WarehouseAccessService` 尚不存在。

- [ ] **Step 3: 实现员工认证**

在 `StoreAuthService.login` 的 switch 增加：

```java
case StoreIdentities.EMPLOYEE -> loginEmployee(code, rawPassword);
```

注入 `GlobalAccountService`、`SysUserMapper`、`ISysPermissionService`、`ISysTenantService`。员工登录逻辑：

```java
String tenantId = globalAccountService.resolveTenantByUsername(username);
return TenantHelper.dynamic(tenantId, () -> {
    SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
        .eq(SysUser::getUserName, username));
    if (user == null) throw new ServiceException("企业子账号不存在");
    if (!"0".equals(user.getStatus())) throw new ServiceException("企业子账号已停用");
    checkEmployeeLoginAllowed(tenantId);
    checkPasswordRetry(username, rawPassword, user.getPassword());
    StoreLoginUser login = baseUser(tenantId, user.getUserId(), StoreIdentities.EMPLOYEE);
    login.setUserType("sys_user_employee");
    login.setUsername(user.getUserName());
    login.setNickname(user.getNickName());
    login.setDisplayName(user.getNickName());
    login.setDeptId(user.getDeptId());
    login.setMenuPermission(permissionService.getMenuPermission(user.getUserId()));
    login.setRolePermission(permissionService.getRolePermission(user.getUserId()));
    return login;
});
```

`checkEmployeeLoginAllowed` 使用 `ISysTenantService.queryByTenantId`，拒绝不存在、停用或过期企业；`000000` 平台租户不允许从手机端登录。密码重试使用 `RedisUtils` 和 `@Value("${user.password.maxRetryCount:5}")`、`@Value("${user.password.lockTime:10}")`，键与后台一致。

`StoreAuthController.login` 响应增加 `username`、`permissions`；现有字段保持不变。`StoreLoginBody` 不新增必填字段，员工仍复用 `code/password`。

- [ ] **Step 4: 修复空商家和仓库授权**

`UserScopeService.of` 组装 `visibleMerchantIds` 时过滤 `null`：

```java
storeMapper.selectList(new LambdaQueryWrapper<Store>().in(Store::getId, storeIds))
    .stream().map(Store::getMerchantId)
    .filter(java.util.Objects::nonNull)
    .forEach(visibleMerchantIds::add);
```

新增 `WarehouseAccessService`，核心判定为：

```java
UserScope scope = userScopeService.of(user.getUserId());
boolean allowed = scope.all() || scope.storeIds().contains(warehouseId);
if (!allowed) throw new ServiceException("无权操作该仓库", 403);
```

查询仓库时同时校验 `tenantId`、`orgType=WAREHOUSE`、`status=0`。`requireOrderWarehouse` 还要求订单 `businessChannel=WAREHOUSE` 且 `warehouseId.equals(order.getStoreId())`。

- [ ] **Step 5: 修复子账号范围树的空 `merchant_id`**

`SubUserService.scopeTree` 先按 `orgType` 分区，再对门店按商家分组，禁止直接 `Collectors.groupingBy(Store::getMerchantId)` 处理 `null`。商家节点只挂 `STORE`；仓库使用独立节点：

```java
Map<String,Object> warehouseGroup = new LinkedHashMap<>();
warehouseGroup.put("id", "wgroup");
warehouseGroup.put("label", "企业仓库");
warehouseGroup.put("children", warehouseNodes);
tree.add(warehouseGroup);
```

每个仓库子节点仍为 `id="s"+仓库ID`、`storeId=仓库ID`，使现有提交结构继续使用 `storeIds`。`scopeSummary` 分别统计商家、门店和仓库；全部数据时显示“全部商家与仓库”。

- [ ] **Step 6: 运行定向测试**

Expected: 三个测试类全部通过，且既有 `SaleReportContextResolverTest`、`UserScopeTest` 不回归。

---

### Task 3: 管理端仓库 CRUD 与创建者授权

**Files:**
- Create: `org/service/WarehouseService.java`
- Create: `org/controller/WarehouseController.java`
- Modify: `org/domain/Store.java`
- Modify: `scope/UserScopeService.java`
- Test: `org/service/WarehouseServiceTest.java`

**Interfaces:**
- Produces: `GET /fawrs/warehouse/page`、`GET /fawrs/warehouse/{id}`、`POST /fawrs/warehouse`、`PUT /fawrs/warehouse`、`PUT /fawrs/warehouse/status/{id}/{status}`。
- Produces: `WarehouseService.page(keyword,status,pageQuery)`、`create(Store body)`、`update(Store body)`、`changeStatus(id,status)`。

- [ ] **Step 1: 写失败测试**

测试创建仓库时强制：

```java
assertEquals("WAREHOUSE", saved.getOrgType());
assertNull(saved.getMerchantId());
assertNull(saved.getPassword());
assertNull(saved.getAccountSalespersonId());
assertEquals(tenantId, saved.getTenantId());
```

并验证编码全局唯一、编码/名称必填、停用后不能作为作业仓库、非全部数据权限创建者获得 `user_store_scope` 记录。编辑时客户端提交的 `merchantId/password/orgType` 不能覆盖服务端值。

- [ ] **Step 2: 实现服务和接口**

`WarehouseService` 使用 `StoreMapper`、`UserScopeService`、`UserStoreScopeMapper`。分页条件固定：

```java
wrapper.eq(Store::getOrgType, "WAREHOUSE");
userScopeService.applyStoreQuery(wrapper, Store::getMerchantId, Store::getId, scope);
```

新增 `UserScopeService.grantStore(Long userId, Long storeId)`，幂等写入当前租户和操作人。`WarehouseController` 类级使用：

```java
@RequestMapping("/fawrs/warehouse")
@SaCheckPermission("fawrs:warehouse:list")
```

新增方法单独使用 `fawrs:warehouse:add`，编辑和状态使用 `fawrs:warehouse:edit`。返回前将 `password` 置空。

- [ ] **Step 3: 保持原门店接口只处理门店**

`StoreService.pageList` 在 `orgType` 未传时固定 `STORE`；`getById/add/edit/changeStatus/resetPassword/setAccountSalesperson` 均拒绝非 `STORE`。`StoreAuthService.loginStore` 和 `loginStaff` 的门店查询增加 `orgType=STORE`。`WorkbenchService` 门店计数、`ReportService` 门店排行、`ScreenService` 地图查询增加 `orgType=STORE` 或 `business_channel=STORE`，按各查询现有表别名实现。

- [ ] **Step 4: 运行测试**

```bash
cd server && JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
  mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='WarehouseServiceTest,SaleReportContextResolverTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。

---

### Task 4: 仓库扫码暂存后的统一发货上报

**Files:**
- Create: `sales/dto/WarehouseShipBody.java`
- Create: `sales/service/WarehouseCodeInputParser.java`
- Create: `sales/service/WarehouseShipService.java`
- Create: `sales/controller/StoreWarehouseController.java`
- Modify: `sales/service/SaleReportContextResolver.java`
- Modify: `sales/service/SaleSubmitOptions.java`
- Modify: `sales/service/SaleService.java`
- Modify: `qrcode/service/QrcodeScanService.java`
- Modify: `qrcode/service/QrcodeReportService.java`
- Test: `sales/WarehouseCodeInputParserTest.java`
- Test: `sales/WarehouseShipServiceTest.java`
- Test: `sales/SaleReportContextResolverTest.java`

**Interfaces:**
- Produces: `WarehouseCodeInputParser.Parsed parse(String content)`，`Parsed` 包含 `uniqueValue/sign/raw`。
- Produces: `WarehouseShipService.scan(user,warehouseId,content,ip,ua)` 与 `ship(user,body)`。
- Produces: `POST /store-api/warehouse/scan`、`POST /store-api/warehouse/ship`。

- [ ] **Step 1: 写解析和装配失败测试**

参数化测试覆盖：

```text
https://host/fawrs/qrcode/landing?c=ABC001&s=SIG  -> ABC001 / SIG
ABC001                                             -> ABC001 / null
c=ABC001&s=SIG                                     -> ABC001 / SIG
https://host/x?c=ABC001                            -> 抛出“溯源码链接参数不完整”
空白串、只有 s 参数、非法 URL 编码                  -> 对应明确异常
```

`WarehouseShipServiceTest` mock 码 mapper、签名服务和 `SaleService`，构造两枚同 SKU、一枚另一 SKU，捕获 `SaleSubmitBody` 后断言：

```java
assertEquals(warehouseId, body.getStoreId());
assertEquals(2, body.getItems().size());
assertEquals(2, first.getQty());
assertEquals(List.of("CODE-1", "CODE-2"), first.getTraceCodes());
assertNull(body.getClaimSalespersonId());
assertTrue(body.getSalespersonIds() == null || body.getSalespersonIds().isEmpty());
```

另测重复码、1001 枚、跨租户码、URL 签名错误和已上报码均在调用 `SaleService` 前或状态机中拒绝；`requestId` 原样传入。

- [ ] **Step 2: 扩展销售上下文和选项**

`SaleReportContextResolver` 对 `EMPLOYEE`：

```java
if (StoreIdentities.EMPLOYEE.equals(user.getIdentity())) {
    if (requestedStoreId == null) throw new ServiceException("请选择发货仓库");
    if (!Store.ORG_WAREHOUSE.equals(store.getOrgType())) {
        throw new ServiceException("该组织不是企业仓库");
    }
    warehouseAccess.requireWarehouse(user, store.getId());
    return new SaleReportContext(store, null, null);
}
```

该分支必须放在普通 `MERCHANT/ADMIN` 逻辑之外，并忽略 `requestedClaimSalespersonId`。`Store` 增加常量 `ORG_STORE="STORE"`、`ORG_WAREHOUSE="WAREHOUSE"`。

`SaleSubmitOptions` 增加最后一个字段 `String businessChannel`，保留原六参数构造器并委托：

```java
public SaleSubmitOptions(Long importBatchId, String externalMchId, String externalOrderNo,
                         String externalPayloadHash, LocalDateTime externalSaleTime,
                         boolean allowEmptySalespersons) {
    this(importBatchId, externalMchId, externalOrderNo, externalPayloadHash,
        externalSaleTime, allowEmptySalespersons, "STORE");
}
```

`manualMall` 传 `MALL`，`normal` 传 `STORE`。新增 `warehouse(...)` 工厂或在仓库调用处传 `WAREHOUSE`。

- [ ] **Step 3: 实现仓库码到销售明细的转换**

`WarehouseShipService.ship` 先调用 `warehouseAccess.requireWarehouse`，校验 `contents` 非空且不超过 1000。对每个内容：

1. `WarehouseCodeInputParser.parse`。
2. 按 `uniqueValue` 查询 `QrcodeUniqueCode`；查不到时按现有防伪文案拒绝。
3. `sign != null` 时调用 `signService.verify(user.tenantId, value, code.activityId, sign)`。
4. 用 `LinkedHashSet` 检查本次提交重复。
5. 设置 `skuId=code.skuId`、`barcode=code.barcode`、`qty=1`、`traceCodes=List.of(value)`。

构造 `SaleSubmitBody`：

```java
body.setRequestId(body.getRequestId());
body.setStoreId(warehouseId);
body.setSource("scan");
body.setSalespersonIds(List.of());
body.setClaimSalespersonId(null);
body.setItems(items);
return saleService.submit(user, body, SaleSubmitOptions.warehouse());
```

`SaleService` 设置：

```java
order.setBusinessChannel(options.businessChannel());
order.setReportOperatorType(user.getIdentity());
order.setReportOperatorId(StoreIdentities.STAFF.equals(user.getIdentity())
    ? user.getSalespersonId() : user.getUserId());
order.setReportOperatorName(user.getDisplayName());
```

仓库单的 `merchantId` 直接使用 `reportContext.store().getMerchantId()`，结果为 `null`。`resolveSalespersons` 在 `allowEmptySalespersons=true` 且空列表时返回空，不回退默认店员。

- [ ] **Step 4: 隔离商家活动范围、ERP 和扫描人标识**

`QrcodeReportService.validateMerchantScope` 对 `WAREHOUSE` 或 `order.merchantId == null` 跳过商家白名单；其他渠道行为不变。`ErpPushService` 的销售和退货异步入口在原单 `WAREHOUSE` 时直接返回，不查 ERP 映射、不报错。

`QrcodeScanService.scan` 增加带 `scene` 的重载，旧方法继续使用 `SCENE_STORE_REPORT`；仓库发货传 `WAREHOUSE_SHIP`，异常和正常记录都使用该场景。`scannerId` 对 `EMPLOYEE` 返回 `employee:<sysUserId>`，不再生成 `employee:null`。

- [ ] **Step 5: 暴露接口并验证权限**

`StoreWarehouseController` 类级路径 `/store-api/warehouse`，`/options` 仅要求 `EMPLOYEE`；`/scan`、`/ship` 使用：

```java
@SaCheckPermission("fawrs:warehouse:ship")
```

由于员工 `userType=sys_user_employee` 且登录时加载了 `menuPermission`，注解由现有 `SaPermissionImpl` 生效。方法从 `FawrsLoginHelper.current()` 取用户，不接受客户端操作人 ID。

- [ ] **Step 6: 运行定向测试**

Expected: 解析、装配、上下文和既有 `SaleServiceImportOptionsTest` 全部通过。再运行 `QrcodeReportServiceTest` 或现有对应测试，确认普通门店仍写原渠道和原操作人。

---

### Task 5: 扫码退货、操作留痕与仓库领奖接待

**Files:**
- Create: `sales/dto/WarehouseReturnScanBody.java`
- Create: `sales/service/WarehouseReturnService.java`
- Modify: `sales/dto/SaleReturnBody.java`
- Modify: `sales/service/SaleReturnService.java`
- Modify: `sales/domain/SaleReturnOrder.java`
- Modify: `qrcode/service/QrcodeStaffWecomPolicy.java`
- Modify: `qrcode/service/QrcodeStaffWecomService.java`
- Modify: `qrcode/service/QrcodeLandingService.java`
- Test: `sales/WarehouseReturnServiceTest.java`
- Test: `sales/SaleReturnServiceWarehouseAuthorizationTest.java`
- Test: `qrcode/QrcodeStaffWecomPolicyWarehouseTest.java`

**Interfaces:**
- Produces: `WarehouseReturnService.scan(user,warehouseId,content)`、`submit(user,SaleReturnBody)`。
- Produces: `POST /store-api/warehouse/return/scan`、`POST /store-api/warehouse/return`。
- `SaleReturnBody` 增加可空 `warehouseId`；普通门店请求不传。

- [ ] **Step 1: 写退货失败测试**

覆盖以下断言：

- 扫码通过当前 `cycle.orderId` 找到本仓原单，返回 `orderItemId/uniqueValue/cycleId/orderNo`。
- 原单为 `STORE`、其他仓库、其他企业、周期已退货或不是当前周期时拒绝。
- `submit` 强制 `type=partial`，只允许当前订单的码；写入 `operatorType=employee`、`operatorId` 和 `operatorName`。
- 原 `SaleReturnService` 的支付中拦截、已领奖保留、风险和佣金调用不被绕过。
- 普通 `store/staff` 不传 `warehouseId` 时仍执行原有 `order.storeId == user.storeId`。

- [ ] **Step 2: 扩展退货授权和操作人**

在 `SaleReturnService.submitReturn` 查到原单后：

```java
if (StoreIdentities.EMPLOYEE.equals(user.getIdentity())) {
    warehouseAccess.requireOrderWarehouse(user, order, body.getWarehouseId());
} else if (!order.getStoreId().equals(user.getStoreId())) {
    throw new ServiceException("无权操作该单据", 403);
}
```

`scanReturnCode` 保持原门店逻辑；仓库扫码定位放在新服务。创建 `SaleReturnOrder` 后统一填充：

```java
returnOrder.setOperatorType(user.getIdentity());
returnOrder.setOperatorId(StoreIdentities.STAFF.equals(user.getIdentity())
    ? user.getSalespersonId() : user.getUserId());
returnOrder.setOperatorName(user.getDisplayName());
```

`WarehouseReturnService.submit` 校验 `warehouseId/orderId/requestId/reason/items`，每个 item 数量必须为 1 且恰有一个 `traceCode`，然后调用 `saleReturnService.submitReturn`。它不自行修改码状态。

- [ ] **Step 3: 实现无订单号扫码定位**

解析码后查询 `QrcodeUniqueCode` 和 `currentCycleId`，再查周期和原销售单。返回：

```java
Map.of(
  "orderId", order.getId(),
  "orderNo", order.getOrderNo(),
  "orderItemId", cycle.getOrderItemId(),
  "codeId", code.getId(),
  "cycleId", cycle.getId(),
  "uniqueValue", code.getUniqueValue(),
  "cycleStatus", cycle.getStatus(),
  "rewardOutcome", cycle.getRewardOutcome()
);
```

商品名称、颜色、尺码从 `SaleOrderItem` 快照读取。验签规则与发货一致；异常和正常结果写仓库退货扫描日志，不能因为码已领奖就拒绝退货验码，领奖状态只用于页面提示。

- [ ] **Step 4: 写仓库企微接待测试**

为 `QrcodeStaffWecomPolicy` 增加独立方法，不改变原 `evaluate` 签名：

```java
public static StaffCheckResult evaluateWarehouse(
    QrcodeActivity activity, String configuredUserIds,
    String externalUserid, WeworkExternalContact contact)
```

断言：

- 活动未开启员工校验：`PASS/DISABLED`。
- 开启但 `configuredUserIds` 为空：`WAREHOUSE_CONTACT_MISSING`。
- `externalUserid` 为空：`IDENTITY_MISSING`。
- `contact` 为空：`IDENTITY_ERROR`。
- `followUserIds` 与配置接待成员有交集：`PASS`。
- 无交集：`NOT_FOLLOWING`。

- [ ] **Step 5: 接入领奖落地页**

`QrcodeStaffWecomService.check` 通过 `code.reportStoreId` 查询仓库组织类型。仓库码读取 `TenantWeworkConfig.contactUserids` 并走 `evaluateWarehouse`；普通码继续加载 `claimSalespersonId` 对应店员。`QrcodeLandingService.weworkEntry` 对仓库码不再调用 `OWNER_MISSING` 分支，`claimSalespersonId` 保持 `null`，由 `QrcodeContactWayService.createOrReuse(code,null)` 使用全局接待成员生成“联系我”二维码。

仓库码仍要求添加配置中的企业接待成员；不得直接放行到领奖。商城分销员映射不参与该分支。

- [ ] **Step 6: 运行测试**

```bash
cd server && JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
  mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='WarehouseReturnServiceTest,SaleReturnServiceWarehouseAuthorizationTest,QrcodeStaffWecomPolicyWarehouseTest,AfterSaleQueryServiceTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`，既有售后测试不回归。

---

### Task 6: 仓库手机端订单查询与空商家兼容

**Files:**
- Modify: `sales/service/SaleService.java`
- Create: `sales/service/WarehouseOrderQueryService.java`
- Modify: `sales/controller/StoreWarehouseController.java`
- Test: `sales/WarehouseOrderQueryServiceTest.java`
- Test: `sales/SaleServiceDetailNullMerchantTest.java`

**Interfaces:**
- Produces: `GET /store-api/warehouse/order/page`、`GET /store-api/warehouse/order/{id}`。
- 分页参数：`warehouseId` 必填、`startDate/endDate/status/keyword/pageNum/pageSize`。

- [ ] **Step 1: 写失败测试**

测试分页条件包含 `business_channel=WAREHOUSE`、`store_id=warehouseId`，并拒绝未授权仓库；详情遇到 `merchantId=null` 不抛 NPE，返回 `merchantName="企业直营"`、`warehouseName`、操作人和商品码。普通商家详情仍校验 `Objects.equals(order.merchantId,user.merchantId)`，不能因空商家而越权。

- [ ] **Step 2: 实现查询**

复用 `SaleService.detail(orderId,user)`，将商家判断改为：

```java
boolean merchantOk = StoreIdentities.MERCHANT.equals(user.getIdentity())
    && java.util.Objects.equals(order.getMerchantId(), user.getMerchantId());
boolean storeOk = !StoreIdentities.MERCHANT.equals(user.getIdentity())
    && java.util.Objects.equals(order.getStoreId(), user.getStoreId());
boolean employeeOk = StoreIdentities.EMPLOYEE.equals(user.getIdentity())
    && warehouseAccess.canViewOrder(user, order);
```

仓库查询服务先校验仓库，再调用 `saleOrderMapper` 分页；详情通过后调用 `saleService.detail`。返回 Map 增加 `businessChannel`、`operatorName`、`merchantName` 和 `warehouseName`。

- [ ] **Step 3: 全局空商家审计**

运行：

```bash
rg -n "getMerchantId\(\)\.equals|merchant_id.*not null|IN \(.*merchant" \
  server/ruoyi-modules/fawrs-business/src/main/java \
  server/ruoyi-modules/fawrs-business/src/main/resources
```

逐一修复仓库单可能经过的 `SaleService.detail`、报表聚合、溯源详情、售后详情和落地页展示：使用 `Objects.equals`、空值显示“企业直营”，商家维度过滤只在商家集合非空时拼接。不得把 `null` 当成某个商家 ID。

- [ ] **Step 4: 运行测试**

Expected: 新增测试、`AfterSaleQueryServiceTest`、`QrcodeRecordServiceTest` 和 `ReportServiceTest`（若存在）通过。

---

### Task 7: Admin 仓储页面、子账号树和渠道展示

**Files:**
- Create: `admin/src/api/fawrs/warehouse.ts`
- Create: `admin/src/views/fawrs/warehouse/index.vue`
- Modify: `admin/src/api/fawrs/types.ts`
- Modify: `admin/src/api/fawrs/store.ts`
- Modify: `admin/src/views/fawrs/subuser/index.vue`
- Modify: `admin/src/views/fawrs/sale/index.vue`
- Modify: `admin/src/views/fawrs/aftersale/index.vue`
- Modify: `admin/src/views/fawrs/report/index.vue`
- Test: `admin/src/views/fawrs/warehouse/warehouseUtils.test.ts`

**Interfaces:**
- Produces: `WarehouseVO/WarehouseForm`、`listWarehouse/getWarehouse/addWarehouse/updateWarehouse/changeWarehouseStatus`。
- `StoreQuery.orgType` 对旧门店页面固定为 `STORE`；销售查询新增可选 `businessChannel`。

- [ ] **Step 1: 写渠道展示工具测试**

新增 `warehouseChannelLabel(value)` 和 `warehouseMerchantLabel(row)`，测试：

```ts
expect(warehouseChannelLabel('WAREHOUSE')).toBe('仓库发货')
expect(warehouseChannelLabel('MALL')).toBe('商城补报')
expect(warehouseMerchantLabel({ businessChannel: 'WAREHOUSE', merchantId: null })).toBe('企业直营')
expect(warehouseMerchantLabel({ merchantId: 20, merchantName: '商家A' })).toBe('商家A')
```

运行：

```bash
cd admin && npx vitest run src/views/fawrs/warehouse/warehouseUtils.test.ts
```

Expected: 初始失败，因为工具尚不存在。

- [ ] **Step 2: 实现仓库 API 和页面**

页面复用现有 `el-card + el-table + pagination + el-dialog` 风格，字段为：

```text
code*、name*、contactName、contactPhone、province、city、district、address、status
```

不显示商家、门店密码、默认店员、领奖归属和店员管理。新建成功提示“仓库已创建，请在子账号数据范围中授权”。操作按钮使用 `v-hasPermi="['fawrs:warehouse:add']"` 和 `['fawrs:warehouse:edit']`。

- [ ] **Step 3: 修改子账号范围树**

`storeMerchantMap` 只映射商家门店。`handleUpdate` 对仓库节点保留现有逻辑：`merchantIds.includes(undefined)` 为 `false`，因此仓库 ID 会进入 `storeIds`。树节点禁用父节点关联选择带来的歧义：`wgroup` 只是分组，提交时忽略 `wgroup`；保存前调用 `collectScope()` 并断言：

```ts
const warehouseIds = checked.filter((key) => key.startsWith('s') && key !== 'wgroup')
```

实际仓库与门店都使用 `s`，无需在提交结构中区分；页面提示“勾选仓库即授予对应仓库作业权限”。

- [ ] **Step 4: 销售和售后增加渠道**

`SaleQuery` 增加 `businessChannel?: 'STORE' | 'WAREHOUSE' | 'MALL'`；筛选下拉为全部门店/仓库/商城补报。列表增加“渠道”“操作人”列，仓库单商家列使用 `warehouseMerchantLabel`。售后详情显示退货操作人。导出请求携带同一渠道条件。

报表页若已有门店维度，增加说明“门店排行不含企业仓库”；不把仓库伪造成商家或门店。若已有渠道汇总卡片，则使用同一 `businessChannel` 参数；没有则不新增复杂图表。

- [ ] **Step 5: 构建和测试**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin && npx vitest run src/views/fawrs/warehouse/warehouseUtils.test.ts \
  src/views/fawrs/sale/mallSaleImportUtils.test.ts
cd admin && npm run build:prod
```

Expected: 测试通过且 `vite build` 成功。

---

### Task 8: 小程序/H5 企业员工登录与仓库作业页

**Files:**
- Modify: `app/src/api/types.ts`
- Modify: `app/src/api/auth.ts`
- Create: `app/src/api/warehouse.ts`
- Modify: `app/src/store/user.ts`
- Modify: `app/src/pages/login/index.vue`
- Modify: `app/src/pages/index/index.vue`
- Modify: `app/src/pages/my/index.vue`
- Modify: `app/src/pages.json`
- Create: `app/src/pages/warehouse/ship.vue`
- Create: `app/src/pages/warehouse/return.vue`
- Create: `app/src/pages/warehouse/orders.vue`
- Create: `app/src/utils/warehouseCart.ts`
- Test/build: `app` 无既有测试框架，使用 `npm run type-check` 和双端构建验证。

**Interfaces:**
- Produces: `StoreIdentity` 增加 `employee`；`LoginResult.permissions?: string[]`、`username?`。
- Produces: `WarehouseOption`、`WarehouseScannedCode`、`WarehouseOrder`。
- Produces: `warehouseCart` 的 `addCode/removeCode/clear/load/save`，本地存储键按 `tenantId + userId + warehouseId` 隔离。

- [ ] **Step 1: 扩展登录和类型**

登录页增加“企业员工”tab。选择后：

- 账号标签为“企业子账号”，placeholder 为 `账号前缀@企业编号`。
- 隐藏店员姓名。
- 不显示门店演示账号提示。
- 调用 `login('employee', code, password)`。

`identityLabel` 返回“企业员工”。首页根据权限显示“仓库发货”“仓库退货”“发货记录”，不再显示 OCR、营业员管理和普通门店报销售入口。权限判断：

```ts
const canShip = computed(() => user.value?.permissions?.includes('fawrs:warehouse:ship')
  || user.value?.permissions?.includes('*:*:*'))
```

退货使用 `fawrs:warehouse:return`。

- [ ] **Step 2: 实现本地暂存工具**

`warehouseCart.ts` 使用 `uni.getStorageSync/setStorageSync`，保存原始扫码内容、唯一值、SKU 快照和扫描时间。重复唯一值返回 `duplicate`，不新增；移除按 `uniqueValue`；切换仓库读取独立键；提交成功后 `clear`。该工具不把购物车当作服务端批次，也不声称跨设备同步。

- [ ] **Step 3: 实现发货页**

页面固定展示当前仓库选择器、扫码按钮、手动输入框、已扫列表、合计件数、移除按钮和“确认发货并上报”。核心流程：

```ts
async function handleContent(content: string) {
  const hit = await scanWarehouseCode(warehouseId.value, content)
  const added = addCode({
    uniqueValue: hit.qrcode!.uniqueValue,
    rawContent: content,
    skuId: hit.skuId,
    productName: hit.productName,
    colorName: hit.colorName,
    sizeName: hit.sizeName
  })
  if (added === 'duplicate') uni.showToast({ title: '本批已扫描', icon: 'none' })
}

async function submit() {
  const result = await shipWarehouse({
    requestId: cryptoRandomId(),
    warehouseId: warehouseId.value,
    contents: cart.value.map((item) => item.rawContent)
  })
  clearCart()
  uni.showModal({ title: '发货成功', content: `${result.orderNo}，共 ${result.totalQty} 件`, showCancel: false })
}
```

扫码优先使用 `uni.scanCode`；H5 不支持相机或用户拒绝权限时保留输入框和扫码枪键盘输入。确认前再次显示件数；提交中禁用按钮，网络超时时沿用同一 `requestId` 重试，不生成新 ID。

- [ ] **Step 4: 实现退货页**

扫码后展示原销售单号、商品/SKU、周期状态、领奖结果和风险提示；加入待退列表。提交时按 `orderId` 分组，每组生成独立 `requestId`，调用：

```ts
submitWarehouseReturn({
  requestId: groupRequestId,
  warehouseId: warehouseId.value,
  orderId: group.orderId,
  reason: '仓库收到退货',
  items: group.codes.map((code) => ({
    orderItemId: code.orderItemId,
    qty: 1,
    traceCodes: [code.uniqueValue]
  }))
})
```

若一组成功、另一组失败，页面保留失败组并明确显示已成功的原单号；不得把已成功组再次提交。支付处理中、已退货和非本仓订单直接展示后端原因。

- [ ] **Step 5: 实现记录页和路由**

`orders.vue` 调 `pageWarehouseOrders`，显示单号、仓库、件数、渠道、操作人、时间和状态；点击进入复用的 `pages/sale/detail`，若该页面只支持普通门店接口，则新增 `pages/warehouse/detail.vue` 并调用仓库详情接口，不放宽普通门店详情鉴权。

`pages.json` 注册：

```text
pages/warehouse/ship    仓库发货扫码
pages/warehouse/return  仓库退货收货
pages/warehouse/orders  仓库发货记录
```

- [ ] **Step 6: 类型检查和双端构建**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd app && npm run type-check
cd app && npm run build:h5
cd app && npm run build:mp-weixin
```

Expected: `vue-tsc` 无新增错误，H5 和微信小程序产物生成成功。若仓库页无法在开发者工具调用相机，使用手动输入完成同一链路，不能把“无相机”作为阻断理由。

---

### Task 9: 全链路回归、OEM 种子和部署文档

**Files:**
- Create: `deploy/V41-DEPLOY.md`
- Regenerate: `server/script/sql/fawrs/fawrs-oem-seed.sql`
- Modify: `README.md` 或现有功能文档（仅在功能清单需要时）

**Interfaces:**
- Produces: 可执行的 V41 上线顺序、冒烟用例、回滚边界和 OEM 空库种子。

- [ ] **Step 1: 运行业务模块回归**

```bash
cd server && JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
  mvn -pl ruoyi-modules/fawrs-business -am test
```

Expected: `fawrs-business` 全部测试通过。若存在与本次无关的历史失败，必须列出测试名和失败原因，不能声称全模块通过。随后运行 Demo ERP 的 5 项测试和 Admin 定向测试。

- [ ] **Step 2: 本地数据库端到端验证**

在本地 `fawrs_test` 执行 V41，准备两个仓库和一个仓管子账号，验证：

1. 只授权仓库 A 时，仓库 B 的 options、scan、ship、return、详情均拒绝。
2. 发货两枚同 SKU 码和一枚另一 SKU 码，核对 `sale_order/sale_order_item/sale_order_qrcode/qrcode_code_cycle/qrcode_unique_code`。
3. 核对 `merchant_id IS NULL`、`business_channel='WAREHOUSE'`、`report_operator_id=sys_user.user_id`、无 `sale_order_salesperson`、无佣金记录。
4. 退货一枚已上报码和一枚已领奖码；核对历史支付/领取记录仍在，当前周期为 `RETURNED`，退货单操作人正确。
5. 对退货后的同一码再次发货，核对 `cycle_no` 增加且当前周期指向新记录。
6. 支付单处于 `PROCESSING/UNKNOWN` 时退货被拒绝。
7. 普通门店登录、商家代报、店员报销售、商城 Excel 补报和售后查询保持原行为。

不得在该步骤连接或修改生产 RDS。

- [ ] **Step 3: 重新生成 OEM 种子**

```bash
cd /Users/mac/dev/FA-WSRS
MYSQL_BIN=/usr/local/mysql-5.7.10-osx10.9-x86_64/bin/mysql \
MYSQL_PASS=133301 MAX_VERSION=41 deploy/gen-oem-seed.sh
```

注意脚本通过 `dirname "$MYSQL_BIN"` 查找同名 `mysqldump`；若该目录没有 `mysqldump`，同时显式设置 `MYSQLDUMP=/usr/local/mysql-5.7.10-osx10.9-x86_64/bin/mysqldump`。 Expected: 种子由脚本生成，不手工编辑，并包含 `org_type`、`business_channel`、操作人列、`9017` 系列菜单和 `warehouse` 角色定义。

- [ ] **Step 4: 编写部署文档**

`deploy/V41-DEPLOY.md` 按以下顺序写明：

```text
确认已执行 V40并备份
→ 执行 warehouse-v41-preflight.sql
→ 执行 V41__warehouse_ship_return.sql
→ 部署 ruoyi-admin.jar 并重启 fawrs-server
→ 部署 Admin dist、H5 dist 和微信小程序
→ 新建/核对仓库
→ 为仓管角色勾选仓库数据范围
→ 用完整企业子账号登录 H5/小程序
→ 执行发货、退货、跨仓拒绝和重复码冒烟
```

明确无需新增环境变量、无需修改 Nginx 路径；微信小程序需重新上传/发布，H5 需刷新缓存。回滚只恢复旧 jar 和前端包，保留 V41 列与数据，不执行破坏性 DDL。

- [ ] **Step 5: 最终差异和文档自检**

```bash
git diff --check
rg -n "T[B]D|T[O]DO|implement[ ]later|fill[ ]in[ ]details|稍后补" \
  docs/superpowers/specs/2026-12-29-warehouse-ship-return-design.md \
  docs/superpowers/plans/2026-12-29-warehouse-ship-return.md
git status --short
```

Expected: `git diff --check` 无输出；占位扫描无命中；变更只包含 V41 明确文件和本计划/设计文档。向用户报告真实测试数量、失败项、构建产物路径和未执行的生产步骤。

---

## Self-Review Coverage

- 多仓库与数据授权：Task 2、3、7。
- 企业子账号功能权限：Task 2、4、5、8。
- 扫码暂存、移除、确认统一上报：Task 4、8。
- 发货人只读留痕、无领奖归属和佣金：Task 1、4、6。
- 扫码退货、周期复用、支付中拦截和风险：Task 5。
- 无 `merchant_id` 的订单、报表、详情兼容：Task 2、3、6、7。
- 门店/仓库渠道区分及门店排行排除：Task 1、3、6、7。
- 企微全局接待成员与普通员工归属不变：Task 5。
- H5/小程序双端和手动输入兜底：Task 8。
- MySQL 5.7、OEM 种子、预检、部署和回滚：Task 1、9。

# 门店店员企微资料自动获取实施计划

**Goal:** 让门店账号在店员弹窗内完成企微成员选择和专属二维码生成，同时不扩大企微配置权限。

**Architecture:** 在现有 `SalespersonController` 增加两个门店范围接口，复用 `WeworkStaffMappingService` 的成员同步与二维码能力；前端改造 `store/index.vue` 的领奖资料弹窗，`store.ts` 增加对应 API。

**Tech Stack:** Java 17、Spring Boot 3、JUnit 5 + Mockito、Vue 3 + TypeScript + Element Plus。

## Global Constraints

- 不执行 SQL，不修改菜单、角色、租户套餐或权限标识。
- 所有接口必须校验当前租户、门店归属和 `UserScopeService` 数据范围。
- 不记录或回显企微 Secret、access token、回调密钥、支付私钥。
- 不操作租户 `952446` / `baotuxiong` 的正式商品、溯源码、领取或支付数据。
- 未经用户明确要求，不提交、不推送、不创建部署压缩包。

### Task 1: 门店范围接口的失败测试与实现

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/org/controller/SalespersonControllerWecomTest.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/SalespersonController.java`

**Tests:**

```java
@Test
void memberSyncStopsWhenStoreIsNotVisible() {
    when(storeMapper.selectById(STORE_ID)).thenReturn(store());
    when(userScopeService.current()).thenReturn(UserScope.unrestricted());
    doThrow(new ServiceException("无权访问该门店")).when(userScopeService)
        .checkStoreVisible(any(), eq(MERCHANT_ID), eq(STORE_ID));

    assertThrows(ServiceException.class, () -> controller.syncWecomMembers(STORE_ID));
    verifyNoInteractions(staffMappingService);
}

@Test
void qrGenerationRejectsSalespersonOutsidePathStoreBeforeWecomCall() {
    doThrow(new ServiceException("店员不存在或不属于当前门店")).when(salespersonWecomService)
        .requireBelonging(TENANT, SALESPERSON_ID, STORE_ID);

    assertThrows(ServiceException.class,
        () -> controller.generateStaffQr(STORE_ID, SALESPERSON_ID, new QrBody(true)));
    verifyNoInteractions(staffMappingService);
}
```

运行定向测试确认新方法和构造依赖不存在导致 RED，然后实现：

```java
@GetMapping("/wecom-members/{storeId}")
public R<SyncResult> syncWecomMembers(@PathVariable Long storeId) {
    UserScope scope = checkStoreVisible(storeId);
    return R.ok(staffMappingService.syncMembers(LoginHelper.getTenantId(), scope));
}

@PostMapping("/qrcode/{storeId}/{id}")
public R<QrView> generateStaffQr(@PathVariable Long storeId, @PathVariable Long id,
                                 @RequestBody(required = false) QrBody body) {
    UserScope scope = checkStoreVisible(storeId);
    salespersonWecomService.requireBelonging(LoginHelper.getTenantId(), id, storeId);
    boolean forceRefresh = body != null && Boolean.TRUE.equals(body.forceRefresh());
    return R.ok(staffMappingService.generateQr(LoginHelper.getTenantId(), scope, id, forceRefresh));
}
```

再次运行测试，并运行 `WeworkStaffMappingServiceTest`、`SalespersonWecomServiceTest`、`QrcodeContactWayReadinessTest`。

### Task 2: Admin 门店弹窗自动获取

**Files:**
- Modify: `admin/src/api/fawrs/store.ts`
- Modify: `admin/src/views/fawrs/store/index.vue`

增加 API：

```ts
export function syncStoreWecomMembers(storeId: number): AxiosPromise<WeworkSyncResult> {
  return request({ url: `/fawrs/org/salesperson/wecom-members/${storeId}`, method: 'get' });
}

export function generateStoreSalespersonQrcode(
  storeId: number, id: number, forceRefresh: boolean
): AxiosPromise<WeworkQrView> {
  return request({
    url: `/fawrs/org/salesperson/qrcode/${storeId}/${id}`,
    method: 'post',
    data: { forceRefresh }
  });
}
```

弹窗使用可搜索、可手工创建的成员选择器；展示成员姓名、`userid` 和已绑定店员。二维码生成前先调用现有资料保存接口。生成成功后更新弹窗与店员列表，失败时保留绑定和弹窗。

### Task 3: 构建与差异检查

```bash
cd admin
npx vue-tsc --noEmit
npm run build:prod

cd ../server
mvn -pl ruoyi-admin -am -DskipTests package

cd ..
git diff --check
```

确认本次文件没有新增 TypeScript 错误、后端测试通过、Admin `dist` 与 `ruoyi-admin.jar` 生成，并且没有 SQL、菜单或套餐变更。

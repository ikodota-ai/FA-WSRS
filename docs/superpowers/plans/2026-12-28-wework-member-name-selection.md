# 企微成员姓名选择增强实施计划

**Goal:** 让全局接待池、企微绑定弹窗和门店领奖资料按姓名识别成员，并暴露详情失败错误码。

**Architecture:** 扩展现有 `MemberView`/`SyncResult` 响应，前端增加统一格式化函数；全局配置页缓存同步到的姓名，不改变持久化值。

**Tech Stack:** Java 17、JUnit 5、Vue 3、TypeScript、Element Plus、Vitest。

### Task 1: 后端错误码和绑定门店

先在 `WeworkStaffMappingServiceTest` 增加失败测试：详情异常包含 `errcode=60011` 时，`firstDetailErrorCode()` 返回 `60011`；已绑定成员的 `boundSalespersonStoreName()` 返回门店名。

再修改 `WeworkStaffModels`：

```java
MemberView(..., Long boundSalespersonId, String boundSalespersonName,
           String boundSalespersonStoreName, ...)
SyncResult(LocalDateTime syncedAt, int detailFailureCount,
           Integer firstDetailErrorCode, List<MemberView> members)
```

在同步循环中提取首个非空错误码，完成后运行定向测试。

### Task 2: 前端统一展示

新增 `admin/src/utils/wecomMember.ts` 和测试，覆盖：

- 有姓名：`张三（zhangsan）`。
- 无姓名：`zhangsan`。
- 多个详情失败时提示数量、首个错误码和可见范围检查建议。

接入企微配置页、集中映射组件和门店弹窗。全局接待池继续提交逗号分隔的 `userid`。

### Task 3: 验证与打包

运行后端相关测试、前端 Vitest、`vue-tsc --noEmit`（仅要求本次文件无新增错误）、`npm run build:prod`、后端打包和 `git diff --check`。

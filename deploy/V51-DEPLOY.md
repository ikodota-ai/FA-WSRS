# V51 移动工作台与多主题部署说明

本包包含 V49、V50 之后尚未部署的业务修复，以及 V51 移动视觉模板、企业版记录中心、移动风控和通知跳转。

## 数据库状态

- 目标生产库已经执行并通过 V50 通知偏好 postcheck，**不要重复执行 V50**。
- V49 不需要 SQL。
- 本次只执行 V51。先在 RDS `fawrs` 库运行 `mobile-v51-preflight.sql`，确认现状；再执行 `V51__mobile_templates_and_risk.sql`；最后运行 `mobile-v51-postcheck.sql`。
- V51 正常结果应包含 `V51 OK`。若出现 `V51 WARNING: menu_id 901103 belongs to another permission`，停止菜单授权相关操作并核对 `901103`，不要强行覆盖其他菜单。
- V51 增加 `tenant_brand.mobile_template` 和 `fawrs:appearance:edit` 权限，并给含 `9011` 的租户套餐及老企业 `admin`、`ops` 角色补权。已经重复执行时，字段和授权会按脚本中的存在性检查跳过。

## 部署步骤

上传 `fawrs-v51-mobile-workbench-20270102.tar.gz` 到服务器 `/tmp`，执行：

```bash
cd /tmp
tar -xzf fawrs-v51-mobile-workbench-20270102.tar.gz
cd fawrs-v51-mobile-workbench-20270102
bash server-update.sh "$PWD"
```

脚本会备份当前后端、Admin 和 H5 到 `/opt/fawrs/backups/<时间戳>`，替换产物、重启 `fawrs-server` 并检查 `http://127.0.0.1:8081/`。它不会修改 `/opt/fawrs/.env`，也不会执行 SQL。

## 部署后验收

1. 强制刷新 Admin 并重新登录。平台“企业管理”和企业移动端“我的 → 移动外观”应能选择三套模板。
2. 企业员工登录 H5，确认 Tab 为“记录”，记录页按权限显示风险、仓库、商城、外观和消息；打开风险列表、详情并测试一次有权限的解除操作。
3. 分别切换三套模板并重新进入首页、记录、风险和消息页，确认导航栏、前景色、卡片和 TabBar 随租户模板变化。
4. 商家老板、店长、店员分别回归登录、扫码报销售、营业员管理和我的佣金，确认身份纠正及路由守卫没有越权或误拦截。
5. 打开一条风控站内消息，确认企业员工且存在数字 `bizId` 时进入原生风险详情；无权限或旧消息仍显示原内容。
6. 微信开发者工具导入 `mp-weixin.tar.gz` 解压后的目录，完成模拟器、真机、订阅消息授权和体验版验收后再上传。构建成功不代表微信登录、订阅消息、企微或支付已验收。

## 回滚

后端和静态资源可使用部署输出的备份目录恢复，然后重启 `fawrs-server`。V51 新增字段和菜单可保留，旧版本程序会忽略；不要删除既有品牌、风险、通知或业务数据。

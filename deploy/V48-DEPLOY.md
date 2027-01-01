# V48 入口 404 修复部署说明

本版本修复顶部“新增企业”的跳转地址，并隐藏当前单机环境未部署的两个外部控制台。只更新 Admin 静态文件和执行菜单 SQL，不替换后端 JAR。

## 修复内容

- 顶部“新增企业”：`/system/tenant` 改为实际菜单路由 `/tenant/tenant`，并自动打开新增企业对话框。
- “Admin 监控”和“任务调度中心”：这两个页面分别依赖独立的 Spring Boot Admin（默认 `9090`）和 SnailJob Server（默认 `8800`）。当前服务器未部署它们，Nginx 也没有对应反代，因此 iframe 内会显示 Admin 的 404 页面。
- V48 只把菜单 `117`、`120` 设为隐藏，不删除页面、权限或角色关联。在线用户、缓存监控、操作日志、登录日志仍可使用；后端业务定时任务继续按现有 `@Scheduled` 配置执行。

## 部署步骤

上传并解压 `fawrs-v48-entry-fix-20261231.tar.gz` 到服务器 `/tmp`，然后执行：

```bash
cd /tmp/fawrs-v48-entry-fix-20261231
bash web-update.sh "$PWD"
```

在 RDS `fawrs` 库执行：

```sql
SOURCE V48__hide_unprepared_monitor_consoles.sql;
```

如果通过宝塔 phpMyAdmin 或 SQL 查询器执行，直接打开并粘贴该 SQL 文件内容运行即可。

最后强制刷新浏览器并重新登录，让前端重新获取动态菜单。

## 验收

1. 平台超级管理员点击顶部“新增企业”，进入“企业管理”并自动打开新增对话框。
2. “系统监控”下不再显示“Admin 监控”和“任务调度中心”。
3. 原有“在线用户”“缓存监控”“操作日志”“登录日志”可正常打开。
4. 若 V47 尚未执行，收费项目仍按 V47 文档另行迁移；本包附带 V47 SQL，可在确认 `9115` 未被占用后执行。

## 以后启用控制台

先部署对应服务并配置 Nginx：

- `/admin/` 反代到 `127.0.0.1:9090/admin/`。
- `/snail-job/` 反代到 `127.0.0.1:8800/snail-job/`，并按 SnailJob 要求支持 WebSocket/SSE。

确认控制台可独立访问后，再执行：

```sql
UPDATE sys_menu SET visible = '0' WHERE menu_id IN (117, 120);
```

不要仅恢复菜单显示而不部署服务，否则会再次出现 iframe 404。

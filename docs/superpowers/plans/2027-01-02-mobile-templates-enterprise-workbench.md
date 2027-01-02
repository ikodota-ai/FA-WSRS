# Mobile Templates And Enterprise Workbench Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 交付三套企业可选移动皮肤、商家/企业双版本记忆，以及企业员工原生风控待办。

**Architecture:** 复用 `tenant_brand` 和现有登录/权限体系，以设计令牌驱动全部 Uni-app 页面；移动风控接口复用 `RiskQueryService` 与 `RiskAlertService`，通知通过 `bizId` 关联预警。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、Vue 3、TypeScript、Uni-app、SCSS、MySQL。

## Global Constraints

- 保留工作区现有未提交修复，不回滚、不整体暂存。
- 未经用户明确要求，不提交、不推送、不部署。
- 数据库新增脚本必须可重复执行，并提供生产升级说明。
- 不记录明文密钥、完整 openid/unionid 或支付凭证。

---

### Task 1: 品牌模板配置

**Files:** `TenantBrand.java`、`BrandService.java`、平台控制器、品牌类型与测试、V51 SQL。

- [x] 用测试覆盖缺省模板、合法模板、非法模板和企业越权修改。
- [x] 增加 `mobile_template` 字段和公共品牌返回值。
- [x] 增加企业管理员读取/保存自身外观的接口，平台仍可维护任意租户。

### Task 2: 移动端设计令牌与版本记忆

**Files:** `App.vue`、`uni.scss`、`styles/mobile.scss`、`store/theme.ts`、`store/workspace.ts`、登录页、首页、我的、TabBar 配置。

- [x] 测试模板归一化、版本默认值、非法缓存和身份纠正。
- [x] 建立 A/B/C 主题变量及通用页面、卡片、按钮、表单、状态样式。
- [x] 登录按版本过滤身份并记忆；退出和切换版本清理状态。
- [x] 首页按真实身份、权限和风险待办渲染。

### Task 3: 移动风控接口与页面

**Files:** `risk/controller/MobileRiskController.java`、`risk/service/MobileRiskService.java`、相关测试、`app/src/api/risk.ts`、`pages/risk/list.vue`、`pages/risk/detail.vue`、通知跳转。

- [x] 先写授权和跨租户失败测试并确认失败。
- [x] 实现列表、详情、解除接口，复用现有查询和解除服务。
- [x] 注册页面路由、访问规则和消息 `bizId` 跳转。

### Task 4: 全页面视觉统一

**Files:** 销售、佣金、通知、组织、仓库和隐私页面。

- [x] 将内联通用颜色、卡片、表单和按钮替换为共享语义类。
- [x] 检查加载、空数据、错误、禁用和危险操作状态。
- [x] 保持业务事件、接口参数和扫码流程不变。

### Task 5: 验证与交付

- [x] 运行后端业务模块全量测试。
- [x] 运行前端权限/主题测试、类型检查、H5 与微信小程序构建。
- [x] 使用浏览器检查三套主题的登录、首页、消息和风控页面。
- [x] 更新审计文档、V51 部署 SQL 与未完成的真机验收项。

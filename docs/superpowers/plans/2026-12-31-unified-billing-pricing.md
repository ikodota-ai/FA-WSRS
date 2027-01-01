# 收费项目统一入口 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将按件充值档位和包期服务价格统一为带权限页签的“收费项目”页面，同时保留旧链接与权限。

**Architecture:** 新增纯前端页签权限工具和统一页面，复用现有两个价格管理组件。V47 只调整菜单入口、组件路径、可见性和角色授权，不修改后端 API 或业务数据。

**Tech Stack:** Vue 3、TypeScript、Element Plus、Vitest、MySQL 5.7。

## Global Constraints

- 不合并价格表、支付单或订单类型。
- 不把 `9102/9113` 的 API 权限额外授予仅有另一项权限的角色。
- 不修改生产 RDS 数据；SQL 只在本地一次性数据库验证。
- 不执行 Git commit/push，除非用户另行明确要求。

---

### Task 1: 页签选择纯函数

**Files:**
- Create: `admin/src/views/fawrs/platform/pricingTabs.ts`
- Test: `admin/src/views/fawrs/platform/pricingTabs.test.ts`

**Interfaces:**
- `pricingTabs(permissions: string[]): PricingTab[]`
- `resolveInitialTab(path: string, queryTab: unknown, available: PricingTab[]): PricingTab | null`

- [x] 先写双权限、单权限、超管、旧路径和非法 query 的失败测试。
- [x] 运行 Vitest 确认因模块不存在失败。
- [x] 实现权限过滤和初始页签解析，重跑至通过。

### Task 2: 统一页面

**Files:**
- Create: `admin/src/views/fawrs/platform/pricing/index.vue`
- Modify: `admin/src/views/fawrs/platform/package.vue`
- Modify: `admin/src/views/fawrs/platform/servicePlan.vue`

- [x] 实现收费方式说明、权限页签、旧路径初始化和无权限空状态。
- [x] 复用现有档位与服务价格组件，补充各自适用计费模式的说明。
- [x] 运行 Admin 全量测试与生产构建：17 个测试文件、70 项通过；ESLint 通过；`pnpm build:prod` 成功。

### Task 3: V47 菜单迁移与发布

**Files:**
- Create: `server/script/sql/fawrs/V47__unified_billing_pricing_menu.sql`
- Create: `deploy/pricing-v47-preflight.sql`
- Create: `deploy/pricing-v47-postcheck.sql`
- Create: `deploy/V47-DEPLOY.md`

- [x] 新增 `9115`，隐藏 `9102/9113`，将三个菜单组件指向统一页面，并按旧菜单授权 `9115`。
- [x] 在本地 MySQL 5.7 以事务验证预检、连续执行 V47 两次、独立角色授权和后检，完成后回滚。
- [x] 生成 Admin + SQL 的小体积发布包、校验和与部署命令：`deploy/out/fawrs-v47-pricing-20261231.tar.gz`（4.4 MB），SHA256 `90db64e91fe4b22f59d532fa9b95ff6bfc2903e38d35756323ef1c9ee3a936c2`。已在临时 `FAWRS_HOME` 验证 `web-update.sh` 的备份、替换和旧 assets 保留。

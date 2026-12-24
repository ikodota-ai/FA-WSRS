# 产品官网介绍页 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为微信开放平台审核提供公开产品官网，同时保留现有后台和门店端访问方式。

**Architecture:** 单文件静态官网放在 Admin 的 `public` 目录，构建时原样复制；Nginx 仅对精确根路径切换到官网，其他路径维持现状。

**Tech Stack:** HTML5、内联 CSS/SVG、原生 JavaScript、Nginx、Vite 静态资源复制。

**状态：** 本地开发、浏览器验证、Admin 构建和 Nginx 行为验证已完成；生产服务器尚未部署。

## Global Constraints

- 不修改 Vue 路由、登录守卫和业务接口。
- 不引入外部字体、图片、统计脚本或 CDN。
- 不虚构公司联系方式、备案信息、客户案例或数据。
- 不自动提交或推送当前工作区中的其他未提交改动。

---

### Task 1: 建立官网内容验收检查

**Files:**
- Create: `admin/.official-content-check.mjs`（临时验证脚本，验收后删除）
- Test: `admin/public/official.html`

**Interfaces:**
- Produces: 可重复执行的静态内容检查，退出码 0 表示通过。

- [x] **Step 1: 编写检查并确认因文件缺失而失败**

检查文件存在、`lang="zh-CN"`、viewport、产品名、五个业务环节、登录 `/login`、门店端 `/h5/`，并禁止外部 `http(s)` 资源。

- [x] **Step 2: 运行检查**

Run: `node admin/.official-content-check.mjs`
Expected: FAIL，提示官网文件不存在。

### Task 2: 实现单文件响应式官网

**Files:**
- Create: `admin/public/official.html`

**Interfaces:**
- Consumes: Task 1 的内容要求。
- Produces: 可直接由任意静态服务器托管的完整页面。

- [x] **Step 1: 写入语义化 HTML、内联样式和装饰 SVG**

按设计文档实现导航、首屏、业务链路、能力、角色、安全和页尾；使用相对站内链接。

- [x] **Step 2: 运行静态内容检查**

Run: `node admin/.official-content-check.mjs`
Expected: PASS。

### Task 3: 浏览器与构建验证

**Files:**
- Verify: `admin/public/official.html`
- Verify: `admin/dist/official.html`

- [x] **Step 1: 本地静态服务并检查桌面/移动端**

使用临时 HTTP 服务和 Playwright 打开页面，检查控制台错误、横向溢出、主要锚点和入口链接，并保存截图。

- [x] **Step 2: 构建 Admin**

Run: `pnpm build:prod`（在 `admin/` 下）
Expected: exit 0，`dist/official.html` 存在且与源文件一致。

### Task 4: Nginx 与部署包

**Files:**
- Modify: `deploy/nginx.conf`
- Create: `deploy/out/fawrs-official-page-20261218/nginx-official.conf`
- Create: `deploy/out/fawrs-official-page-20261218/UPGRADE.md`

- [x] **Step 1: 增加精确根路径配置**

在现有 `location /` 前加入 `location = /`，使用 Admin dist 下的 `official.html`；增加可选的 `location = /official`。

- [x] **Step 2: 生成仅含官网文件和 Nginx 片段的升级包**

包内包含 `official.html`、Nginx 片段、校验和与部署说明，避免携带尚未部署的 V32–V34 前后端改动。

- [x] **Step 3: 最终核对**

运行静态检查、比较包内文件 SHA256，并确认没有修改业务代码。

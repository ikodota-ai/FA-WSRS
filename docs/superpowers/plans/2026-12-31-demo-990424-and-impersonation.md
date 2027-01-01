# 990424 Demo Data And Platform Impersonation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a repeatable, realistic demo tenant `990424` and let authorized platform operators enter a tenant as its administrator with audit and return controls.

**Architecture:** Keep the legacy SQL seed for `100001/100002` tests. Add a dedicated transactional `DemoShowcaseSeeder` for `990424`, selected by `DemoResetService`; preserve credentials and financial evidence. Add V45 schema/menu migration and a platform impersonation service that issues a short-lived Admin token. The Vue Admin stores the original platform token in `sessionStorage` and displays a return banner.

**Tech Stack:** Java 17, Spring Boot, Sa-Token, MyBatis-Plus, `JdbcTemplate`, MySQL 5.7, Vue 3, TypeScript, Element Plus, Vitest, Maven, npm.

## Global Constraints

- Only tenant `990424` may be cleaned or seeded by the showcase path; never modify `000000` or `952446` business rows.
- Preserve `admin_demo`, the root department, tenant/package/expiry/billing account, all real WeWork/payment fields, `qrcode_secret`, ERP/brand/notify settings, authorizer rows, tenant `sys_config`, and tenant mall binding.
- Abort reset for non-mock successful, processing, or unknown real payouts rather than deleting financial evidence.
- No real payment, WeWork, SMS, or OCR call is made by demo seeding.
- Do not commit, push, or deploy unless the user explicitly asks.
- Use Node `v22.22.2` for Admin tests/build.

---

### Task 1: V45 Migration And Demo Configuration

**Files:**
- Create: `server/script/sql/fawrs/V45__demo_showcase_and_impersonation.sql`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/demo/DemoModeService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/demo/DemoController.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/DemoModeIntegrationTest.java`

**Interfaces:**
- Produces: `fawrs:platform:impersonate`, `fawrs:platform:demoReset`, table `platform_impersonation_log`.
- Produces: platform config rows read only from tenant `000000`.

- [ ] Add idempotent `CREATE TABLE IF NOT EXISTS platform_impersonation_log` and menu IDs `9111/9112` with `INSERT ... SELECT ... WHERE NOT EXISTS`.
- [ ] Update only `000000` demo config: tenants `990424`, reset time `04:00`; leave mode unchanged until the showcase has passed local verification.
- [ ] Conditionally restore the platform `demo` user/role/scope only when tenant `990424` exists; never create it on a clean OEM database without that tenant.
- [ ] Add `.eq(SysConfig::getTenantId, "000000")` to `DemoModeService.configValue`.
- [ ] Change demo banner copy from A/B to a generic demo-enterprise message.
- [ ] Extend the existing integration test to prove same-key config rows in another tenant cannot change platform mode.

### Task 2: Showcase Seeder Skeleton, Safety And Organization

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/demo/showcase/DemoShowcaseSeeder.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/demo/showcase/DemoShowcaseData.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/demo/showcase/DemoShowcaseCleaner.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/demo/DemoResetService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/DemoShowcaseSafetyTest.java`

**Interfaces:**
- Consumes: `DemoModeService.demoTenants()`.
- Produces: `boolean supports(String tenantId)` and `void reset()` for the single showcase tenant.

- [ ] Write a failing safety test for a real `qrcode_payment_order` in `SUCCESS`/`PROCESSING`/`UNKNOWN` state and verify the cleaner throws before deletion.
- [ ] Implement `DemoShowcaseCleaner.assertNoProtectedFinancialEvidence()` using explicit status/channel predicates and a stable error code.
- [ ] Implement ordered deletion by foreign-key dependency. Every statement includes `tenant_id='990424'`; user/role relation deletes use selected user IDs.
- [ ] Preserve the existing administrator by resolving users with role key `admin` instead of deleting all `sys_user` rows.
- [ ] Seed departments, role-menu synchronization, four employee accounts, two merchants, four stores, one warehouse, and store managers/staff.
- [ ] Verify account lookup rules: merchant uses full `username@merchantCode`, store uses store code, staff uses store code plus exact name, employee uses full `sys_user.user_name`.

### Task 3: Products, Codes, Sales And After-Sales

**Files:**
- Modify: `DemoShowcaseData.java`
- Modify: `DemoShowcaseSeeder.java`
- Test: local disposable MySQL schema verification plus `DemoShowcaseSafetyTest`

**Interfaces:**
- Produces: fixed merchant/store/salesperson/product/sku/activity/batch/code IDs reused by later transaction rows.

- [ ] Seed 8 products, 32 SKUs, 32 barcodes and a print template with product snapshot data.
- [ ] Seed one active and one finished activity with prize tiers, quantities and budget values.
- [ ] Seed 180 unique trace codes with global unique values and statuses `0/1/2`, plus cycles, scan logs, claim logs, location records and add-intent rows.
- [ ] Seed 30 days of sales orders/items/salesperson links/qrcode links, including store and warehouse sources and one returned order.
- [ ] Seed returns, code reactivation, risk rules/events/alerts/actions/recipients and one unresolved alert.
- [ ] Use relative `DATE_SUB(NOW(), INTERVAL n DAY)` timestamps so dashboards remain current after each reset.
- [ ] Run first seed, repeat seed, and inspect counts for every populated domain.

### Task 4: Commission, Mall Fulfillment And Notifications

**Files:**
- Modify: `DemoShowcaseData.java`
- Modify: `DemoShowcaseSeeder.java`
- Test: local disposable MySQL schema verification

**Interfaces:**
- Consumes: order/item/staff/warehouse IDs from Task 3.

- [ ] Seed commission config, records, deductions, recovery rows and one offline/mock payout batch with no real channel transaction IDs.
- [ ] Seed mall orders/items/import rows/change logs, warehouse shipment/items/codes and exceptions across major statuses.
- [ ] Seed notification receivers, bot/template configuration summaries, subscribe quotas, WeWork bindings and delivery logs without real secrets.
- [ ] Verify dashboard aggregate SQL executes against the seeded schema and warehouse/mall sales are not double counted.

### Task 5: Platform Impersonation Backend

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/ImpersonationService.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/PlatformImpersonationController.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/domain/PlatformImpersonationLog.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/mapper/PlatformImpersonationLogMapper.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/PlatformImpersonationIntegrationTest.java`

**Interfaces:**
- `POST /fawrs/platform/tenant/{tenantId}/impersonate` returns `{access_token, tenantId, companyName, username, impersonationId, expiresIn}`.
- `POST /fawrs/platform/impersonation/exit` ends the current marked token.

- [ ] Write failing tests for non-platform rejection, missing permission, `000000` rejection, out-of-scope tenant, disabled tenant, successful admin token, and exit audit.
- [ ] Enforce `PlatformGuard`, `PlatformScopeService`, tenant status and target-user tenant/role checks.
- [ ] Build `LoginUser` with permissions/roles/posts/dept, set client extra and a 30-minute Sa-Token timeout, and mark the TokenSession with impersonation metadata.
- [ ] Insert audit rows with request IP/User-Agent and update logout time/status on exit.
- [ ] Ensure the exit endpoint only logs out a token carrying a valid impersonation marker.

### Task 6: Admin Entry, Banner And Token Restore

**Files:**
- Create: `admin/src/utils/impersonation.ts`
- Modify: `admin/src/api/fawrs/platform.ts` or the existing tenant API module
- Modify: `admin/src/views/fawrs/platform/tenantBilling.vue`
- Modify: `admin/src/layout/index.vue`
- Modify: `admin/src/layout/components/Navbar.vue`
- Test: `admin/src/utils/impersonation.test.ts`

**Interfaces:**
- Consumes: impersonation start/exit endpoints and `Admin-Token` storage.

- [ ] Write failing Vitest cases for saving/restoring/clearing the original token and idempotent marker handling.
- [ ] Implement sessionStorage helpers and a visible banner with target company, operator and return action.
- [ ] Add an “进入企业” action for active non-platform tenants with confirmation and loading state.
- [ ] On start, save the current platform token, replace the Admin token, store target metadata and reload the workspace.
- [ ] On return, call exit, clear the target session, restore the platform token and reload the platform tenant page.
- [ ] Make the normal logout action exit impersonation and restore the platform session rather than stranding the operator at login.

### Task 7: Regression, Local Database Verification And Release Artifact

**Files:**
- Modify: `docs/LAUNCH-READINESS-AUDIT-20261230.md` only if verification status changes.
- Create: `docs/DEMO-990424-ACCOUNTS.md`
- Create deployment package under `deploy/out/`

- [ ] Run `mvn -pl ruoyi-modules/fawrs-business -am test -DskipTests=false` and the relevant `ruoyi-admin` integration tests.
- [ ] Run Admin Vitest and `npm run build:prod` with Node 22.
- [ ] Import the V1–V44 schema into a disposable local database, apply V45, run reset twice, and compare preservation/row-count assertions.
- [ ] Generate `fawrs-v45-demo-impersonation-YYYYMMDD.tar.gz` with jar, Admin/H5 assets if rebuilt, V45 SQL, optional `990424` enable SQL, deployment commands and account list.
- [ ] Report exact production verification SQL and rollback command; do not deploy without explicit instruction.

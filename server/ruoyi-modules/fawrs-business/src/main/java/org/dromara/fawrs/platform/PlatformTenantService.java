package org.dromara.fawrs.platform;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.domain.TenantBillingConfig;
import org.dromara.fawrs.billing.mapper.BillingFlowMapper;
import org.dromara.fawrs.billing.mapper.PayOrderMapper;
import org.dromara.fawrs.billing.service.BillingNotifyService;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.fawrs.scope.TenantScope;
import org.dromara.fawrs.platform.expiry.TenantExpiryService;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.SysUser;
import org.dromara.system.domain.bo.SysTenantBo;
import org.dromara.system.mapper.SysTenantMapper;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.service.ISysTenantService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台总后台（平台域：开户联动 / 停用恢复 / 计费参数 / 手动充值 / 流水 / 支付单 / 运营报表）
 * 跨租户查询统一 TenantHelper.ignore
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformTenantService {

    private final ISysTenantService sysTenantService;
    private final SysTenantMapper sysTenantMapper;
    private final SysUserMapper sysUserMapper;
    private final BillingService billingService;
    private final BillingParamService billingParamService;
    private final BillingNotifyService billingNotifyService;
    private final BillingFlowMapper billingFlowMapper;
    private final PayOrderMapper payOrderMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final PlatformScopeService platformScopeService;
    private final QrcodeScanLogMapper qrcodeScanLogMapper;
    private final QrcodeClaimLogMapper qrcodeClaimLogMapper;
    private final TenantExpiryService tenantExpiryService;
    private final TenantDefaultRoleService tenantDefaultRoleService;
    private final org.dromara.fawrs.identity.GlobalAccountService globalAccountService;

    /**
     * 开户：创建租户（框架同步角色/部门/管理员/字典）→ 自动建计费账户 + 计费参数（平台默认值）
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> openTenant(SysTenantBo bo) {
        if (StringUtils.isBlank(bo.getCompanyName()) || StringUtils.isBlank(bo.getPassword())) {
            throw new ServiceException("公司名/管理员密码不能为空");
        }
        String adminPrefix = StringUtils.isBlank(bo.getUsername()) ? "admin" : bo.getUsername();
        TenantScope scope = platformScopeService.current();
        platformScopeService.assertCanOpen(scope);
        bo.setUsername("admin");
        sysTenantService.insertByBo(bo);
        SysTenant created = sysTenantMapper.selectById(bo.getId());
        if (created == null || StringUtils.isBlank(created.getTenantId())) {
            throw new ServiceException("开户后未查询到企业编号");
        }
        String tenantId = created.getTenantId();
        String adminUsername = globalAccountService.tenantUsername(adminPrefix, tenantId);
        globalAccountService.assertUsernameGloballyFree(adminUsername);
        SysUser admin = TenantHelper.ignore(() -> sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getTenantId, tenantId).eq(SysUser::getUserName, "admin").last("limit 1")));
        if (admin == null) {
            throw new ServiceException("开户后未查询到企业管理员");
        }
        SysUser accountUpdate = new SysUser();
        accountUpdate.setUserId(admin.getUserId());
        accountUpdate.setUserName(adminUsername);
        accountUpdate.setNickName(adminUsername);
        TenantHelper.ignore(() -> sysUserMapper.updateById(accountUpdate));
        bo.setUsername(adminUsername);
        // 计费账户 + 计费参数（继承平台默认值）
        billingService.ensureAccount(tenantId);
        BillingParamService.EffectiveParams defaults = billingParamService.resolve(tenantId);
        TenantBillingConfig config = new TenantBillingConfig();
        config.setTenantId(tenantId);
        config.setPricePerItem(defaults.pricePerItem());
        config.setOverdraftLimit(defaults.overdraftLimit());
        config.setBlockOnOverdraft(defaults.blockOnOverdraft() ? "1" : "0");
        config.setAlertThreshold(defaults.alertThreshold());
        billingParamService.saveTenantConfig(config);
        // V24：开户默认角色（运营/财务/代管），子账号页直接可选
        tenantDefaultRoleService.seedDefaults(tenantId);
        if (!scope.all()) {
            platformScopeService.grantTenant(LoginHelper.getUserId(), tenantId);
        }
        log.info("[PLATFORM] 开户完成 tenant={} company={}", tenantId, bo.getCompanyName());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tenantId", tenantId);
        result.put("companyName", bo.getCompanyName());
        result.put("username", bo.getUsername());
        result.put("balance", 0);
        return result;
    }

    /**
     * 停用/恢复租户
     */
    public void changeTenantStatus(String tenantId, String status) {
        if (!StringUtils.equalsAny(status, "0", "1")) {
            throw new ServiceException("状态值不正确");
        }
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        SysTenant update = new SysTenant();
        update.setStatus(status);
        int rows = sysTenantMapper.update(update, new LambdaQueryWrapper<SysTenant>()
            .eq(SysTenant::getTenantId, tenantId));
        if (rows == 0) {
            throw new ServiceException("租户不存在：" + tenantId);
        }
    }

    /**
     * 租户列表（含余额/计费参数；平台域跨租户）
     */
    public List<Map<String, Object>> tenantList() {
        TenantScope scope = platformScopeService.current();
        if (scope.isEmpty()) {
            return List.of();
        }
        List<SysTenant> tenants = sysTenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
            .ne(SysTenant::getTenantId, PlatformGuard.PLATFORM_TENANT)
            .in(!scope.all(), SysTenant::getTenantId, scope.tenantIds())
            .orderByAsc(SysTenant::getId));
        return TenantHelper.ignore(() -> tenants.stream().map(tenant -> {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("tenantId", tenant.getTenantId());
            row.put("companyName", tenant.getCompanyName());
            row.put("contactUserName", tenant.getContactUserName());
            row.put("contactPhone", tenant.getContactPhone());
            row.put("status", tenant.getStatus());
            row.put("expireTime", tenant.getExpireTime());
            row.put("createTime", tenant.getCreateTime());
            row.put("balance", billingService.balance(tenant.getTenantId()));
            BillingParamService.EffectiveParams params = billingParamService.resolve(tenant.getTenantId());
            row.put("pricePerItem", params.pricePerItem());
            row.put("overdraftLimit", params.overdraftLimit());
            row.put("blockOnOverdraft", params.blockOnOverdraft());
            row.put("alertThreshold", params.alertThreshold());
            return row;
        }).toList());
    }

    /**
     * 手动充值（线下收款；写流水 + 操作人审计）
     */
    public Map<String, Object> manualRecharge(String tenantId, int qty, String remark) {
        if (qty <= 0) {
            throw new ServiceException("充值件数必须大于 0");
        }
        sysTenantExists(tenantId);
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        String operator = PlatformGuard.operator();
        String requestId = "manual:" + tenantId + ":" + System.currentTimeMillis();
        BillingService.ChargeResult result = billingService.charge(tenantId, requestId,
            BillingFlow.BIZ_RECHARGE_MANUAL, null, qty, operator,
            StringUtils.blankToDefault(remark, "线下收款手动充值"));
        billingNotifyService.notifyRechargeSuccessAfterCommit(tenantId, "手动充值", qty);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("balance", result.balance());
        data.put("operator", operator);
        return data;
    }

    private void sysTenantExists(String tenantId) {
        Long count = sysTenantMapper.selectCount(new LambdaQueryWrapper<SysTenant>()
            .eq(SysTenant::getTenantId, tenantId));
        if (count == null || count == 0) {
            throw new ServiceException("租户不存在：" + tenantId);
        }
    }

    /**
     * 计费流水（跨租户）
     */
    public TableDataInfo<BillingFlow> flowPage(String tenantId, String bizType, PageQuery pageQuery) {
        TenantScope scope = platformScopeService.current();
        return TenantHelper.ignore(() -> {
            LambdaQueryWrapper<BillingFlow> wrapper = new LambdaQueryWrapper<BillingFlow>()
                .eq(StringUtils.isNotBlank(tenantId), BillingFlow::getTenantId, tenantId)
                .eq(StringUtils.isNotBlank(bizType), BillingFlow::getBizType, bizType)
                .orderByDesc(BillingFlow::getId);
            platformScopeService.applyTenantQuery(wrapper, BillingFlow::getTenantId, scope);
            Page<BillingFlow> page = billingFlowMapper.selectPage(pageQuery.build(), wrapper);
            return TableDataInfo.build(page);
        });
    }

    /**
     * 支付订单（跨租户）
     */
    public TableDataInfo<PayOrder> payOrderPage(String tenantId, String status, PageQuery pageQuery) {
        TenantScope scope = platformScopeService.current();
        return TenantHelper.ignore(() -> {
            LambdaQueryWrapper<PayOrder> wrapper = new LambdaQueryWrapper<PayOrder>()
                .eq(StringUtils.isNotBlank(tenantId), PayOrder::getTenantId, tenantId)
                .eq(StringUtils.isNotBlank(status), PayOrder::getStatus, status)
                .orderByDesc(PayOrder::getId);
            platformScopeService.applyTenantQuery(wrapper, PayOrder::getTenantId, scope);
            Page<PayOrder> page = payOrderMapper.selectPage(pageQuery.build(), wrapper);
            return TableDataInfo.build(page);
        });
    }

    /**
     * 运营报表（平台视角）
     */
    public Map<String, Object> opsStats() {
        TenantScope scope = platformScopeService.current();
        return TenantHelper.ignore(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            Long tenantCount = sysTenantMapper.selectCount(new LambdaQueryWrapper<SysTenant>()
                .ne(SysTenant::getTenantId, PlatformGuard.PLATFORM_TENANT)
                .in(!scope.all() && !scope.isEmpty(), SysTenant::getTenantId, scope.tenantIds())
                .apply(scope.isEmpty(), "1 = 0"));
            result.put("tenantCount", tenantCount);

            QueryWrapper<BillingFlow> balanceQw = new QueryWrapper<BillingFlow>()
                .select("IFNULL(SUM(CASE WHEN change_qty > 0 THEN change_qty ELSE 0 END),0) AS totalRecharged",
                    "IFNULL(SUM(CASE WHEN change_qty < 0 THEN -change_qty ELSE 0 END),0) AS totalConsumed");
            platformScopeService.applyTenantQuery(balanceQw, "tenant_id", scope);
            Map<String, Object> balanceRow = billingFlowMapper.selectMaps(balanceQw).get(0);
            result.put("totalRechargedQty", balanceRow.get("totalRecharged"));
            result.put("totalConsumedQty", balanceRow.get("totalConsumed"));

            QueryWrapper<BillingFlow> todayQw = new QueryWrapper<BillingFlow>()
                .select("IFNULL(SUM(change_qty),0) AS todayRecharged")
                .likeRight("biz_type", "recharge")
                .ge("create_time", LocalDate.now().atStartOfDay());
            platformScopeService.applyTenantQuery(todayQw, "tenant_id", scope);
            Map<String, Object> todayRow = billingFlowMapper.selectMaps(todayQw).get(0);
            result.put("todayRechargedQty", todayRow.get("todayRecharged"));

            QueryWrapper<SaleOrder> orderQw = new QueryWrapper<SaleOrder>()
                .select("COUNT(*) AS todayOrders", "IFNULL(SUM(total_qty - returned_qty),0) AS todayNetQty")
                .eq("biz_date", LocalDate.now())
                .ne("status", "voided");
            platformScopeService.applyTenantQuery(orderQw, "tenant_id", scope);
            Map<String, Object> orderRow = saleOrderMapper.selectMaps(orderQw).get(0);
            result.put("todayOrders", orderRow.get("todayOrders"));
            result.put("todayNetQty", orderRow.get("todayNetQty"));

            LambdaQueryWrapper<PayOrder> pendingWrapper = new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getStatus, "pending");
            platformScopeService.applyTenantQuery(pendingWrapper, PayOrder::getTenantId, scope);
            Long pendingPay = payOrderMapper.selectCount(pendingWrapper);
            result.put("pendingPayOrders", pendingPay);

            QueryWrapper<QrcodeScanLog> totalScanQw = new QueryWrapper<QrcodeScanLog>().select("COUNT(*) AS cnt");
            platformScopeService.applyTenantQuery(totalScanQw, "tenant_id", scope);
            result.put("totalScans", qrcodeScanLogMapper.selectMaps(totalScanQw).get(0).get("cnt"));

            QueryWrapper<QrcodeScanLog> todayScanQw = new QueryWrapper<QrcodeScanLog>().select("COUNT(*) AS cnt")
                .ge("create_time", LocalDate.now().atStartOfDay());
            platformScopeService.applyTenantQuery(todayScanQw, "tenant_id", scope);
            result.put("todayScans", qrcodeScanLogMapper.selectMaps(todayScanQw).get(0).get("cnt"));

            QueryWrapper<QrcodeScanLog> activeQw = new QueryWrapper<QrcodeScanLog>()
                .select("COUNT(DISTINCT tenant_id) AS cnt")
                .ge("create_time", LocalDate.now().minusDays(6).atStartOfDay());
            platformScopeService.applyTenantQuery(activeQw, "tenant_id", scope);
            result.put("activeTenants7d", qrcodeScanLogMapper.selectMaps(activeQw).get(0).get("cnt"));

            QueryWrapper<QrcodeClaimLog> claimQw = new QueryWrapper<QrcodeClaimLog>()
                .select("COUNT(*) AS cnt", "IFNULL(SUM(amount_fen),0) AS totalFen")
                .eq("status", QrcodeClaimLog.STATUS_SUCCESS);
            platformScopeService.applyTenantQuery(claimQw, "tenant_id", scope);
            Map<String, Object> claimRow = qrcodeClaimLogMapper.selectMaps(claimQw).get(0);
            result.put("totalClaims", claimRow.get("cnt"));
            result.put("totalClaimedYuan", new BigDecimal(claimRow.get("totalFen").toString()).movePointLeft(2));

            result.put("expiringTenants", tenantExpiryService.expiringTenants(scope));
            return result;
        });
    }
}

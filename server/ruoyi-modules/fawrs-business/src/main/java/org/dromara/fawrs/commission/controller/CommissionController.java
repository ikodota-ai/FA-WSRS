package org.dromara.fawrs.commission.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.dto.CommissionOfflineRecoveryBody;
import org.dromara.fawrs.commission.dto.CommissionPayoutBody;
import org.dromara.fawrs.commission.dto.CommissionExportView;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.service.CommissionPayoutService;
import org.dromara.fawrs.commission.service.CommissionQueryService;
import org.dromara.fawrs.commission.service.CommissionSettlementService;
import org.dromara.fawrs.commission.service.StaffCommissionConfigService;
import org.dromara.fawrs.commission.service.StaffWxPayoutService;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/fawrs/commission")
@RequiredArgsConstructor
public class CommissionController {

    private final StaffCommissionConfigService configService;
    private final CommissionQueryService queryService;
    private final CommissionSettlementService settlementService;
    private final CommissionPayoutService payoutService;
    private final StaffWxPayoutService wxPayoutService;
    private final UserScopeService userScopeService;

    @SaCheckPermission("fawrs:commission:list")
    @GetMapping("/config")
    public R<StaffCommissionConfig> config() {
        requireEnterpriseScope();
        return R.ok(configService.get(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:commission:config")
    @PutMapping("/config")
    public R<StaffCommissionConfig> saveConfig(@RequestBody StaffCommissionConfig body) {
        requireEnterpriseScope();
        return R.ok(configService.save(LoginHelper.getTenantId(), body));
    }

    @SaCheckPermission("fawrs:commission:list")
    @GetMapping("/records")
    public TableDataInfo<StaffCommissionRecord> records(
        @RequestParam(required = false) Long salespersonId,
        @RequestParam(required = false) Long storeId,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        PageQuery pageQuery) {
        requireEnterpriseScope();
        return queryService.records(LoginHelper.getTenantId(), salespersonId, storeId, status,
            keyword, startDate, endDate, pageQuery);
    }

    @SaCheckPermission("fawrs:commission:export")
    @GetMapping("/export")
    public void export(
        @RequestParam(required = false) Long salespersonId,
        @RequestParam(required = false) Long storeId,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        HttpServletResponse response) {
        requireEnterpriseScope();
        List<CommissionExportView> rows = queryService.exportRows(LoginHelper.getTenantId(),
            salespersonId, storeId, status, keyword, startDate, endDate);
        ExcelUtil.exportExcel(rows, "店员佣金台账", CommissionExportView.class, response);
    }

    @SaCheckPermission("fawrs:commission:list")
    @GetMapping("/recoveries")
    public TableDataInfo<StaffCommissionRecovery> recoveries(
        @RequestParam(required = false) Long salespersonId,
        @RequestParam(required = false) String status,
        PageQuery pageQuery) {
        requireEnterpriseScope();
        return queryService.recoveries(LoginHelper.getTenantId(), salespersonId, status, pageQuery);
    }

    @SaCheckPermission("fawrs:commission:list")
    @GetMapping("/payouts")
    public TableDataInfo<StaffPayoutOrder> payouts(
        @RequestParam(required = false) Long salespersonId,
        @RequestParam(required = false) String channel,
        @RequestParam(required = false) String status,
        PageQuery pageQuery) {
        requireEnterpriseScope();
        return queryService.payouts(LoginHelper.getTenantId(), salespersonId, channel, status, pageQuery);
    }

    @SaCheckPermission("fawrs:commission:list")
    @GetMapping("/balance")
    public R<StaffCommissionBalance> balance(@RequestParam Long salespersonId) {
        requireEnterpriseScope();
        return R.ok(settlementService.balance(LoginHelper.getTenantId(), salespersonId));
    }

    @SaCheckPermission("fawrs:commission:list")
    @GetMapping("/staff-options")
    public R<List<Map<String, Object>>> staffOptions() {
        requireEnterpriseScope();
        return R.ok(queryService.staffOptions(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:commission:payout")
    @PostMapping("/recoveries/{id}/offline")
    public R<Void> offlineRecovery(@PathVariable Long id,
                                   @RequestBody CommissionOfflineRecoveryBody body) {
        requireEnterpriseScope();
        if (body == null || body.amountFen() == null) {
            throw new ServiceException("追回金额不能为空");
        }
        settlementService.registerOfflineRecovery(LoginHelper.getTenantId(), id, body.amountFen(),
            body.requestNo(), body.transactionNo(), body.voucherUrl(), body.remark(),
            LoginHelper.getUserId(), LoginHelper.getUsername(), LocalDateTime.now());
        return R.ok();
    }

    @SaCheckPermission("fawrs:commission:payout")
    @PostMapping("/payouts/offline")
    public R<StaffPayoutOrder> offlinePayout(@RequestBody CommissionPayoutBody body) {
        requireEnterpriseScope();
        refreshDueCommission(body);
        return R.ok(payoutService.createOffline(LoginHelper.getTenantId(), body,
            LoginHelper.getUserId(), LoginHelper.getUsername(), LocalDateTime.now()));
    }

    @SaCheckPermission("fawrs:commission:payout")
    @PostMapping("/payouts/wx")
    public R<StaffPayoutOrder> wxPayout(@RequestBody CommissionPayoutBody body) {
        requireEnterpriseScope();
        refreshDueCommission(body);
        return R.ok(wxPayoutService.create(LoginHelper.getTenantId(), body,
            LoginHelper.getUserId(), LoginHelper.getUsername(), LocalDateTime.now()));
    }

    @SaCheckPermission("fawrs:commission:payout")
    @PostMapping("/payouts/{id}/sync")
    public R<StaffPayoutOrder> syncPayout(@PathVariable Long id) {
        requireEnterpriseScope();
        return R.ok(wxPayoutService.sync(LoginHelper.getTenantId(), id, LocalDateTime.now()));
    }

    private void refreshDueCommission(CommissionPayoutBody body) {
        if (body != null && body.salespersonId() != null) {
            settlementService.refreshStaff(LoginHelper.getTenantId(), body.salespersonId(),
                LocalDateTime.now());
        }
    }

    private void requireEnterpriseScope() {
        if (!userScopeService.current().all()) {
            throw new ServiceException("佣金台账、配置和付款为企业级权限，仅允许企业管理员或授权内部子账号访问", 403);
        }
    }
}

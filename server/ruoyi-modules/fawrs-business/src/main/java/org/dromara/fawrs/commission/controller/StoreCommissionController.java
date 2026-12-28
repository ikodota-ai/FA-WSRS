package org.dromara.fawrs.commission.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.service.CommissionQueryService;
import org.dromara.fawrs.commission.service.CommissionSettlementService;
import org.dromara.fawrs.commission.service.StaffReceiveBindingService;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/store-api/commission")
@RequiredArgsConstructor
public class StoreCommissionController {

    private final CommissionSettlementService settlementService;
    private final CommissionQueryService queryService;
    private final StaffReceiveBindingService bindingService;

    @GetMapping("/summary")
    public R<StaffCommissionBalance> summary() {
        StoreLoginUser user = requireStaff();
        return R.ok(settlementService.balance(user.getTenantId(), user.getSalespersonId()));
    }

    @GetMapping("/records")
    public TableDataInfo<StaffCommissionRecord> records(
        @RequestParam(required = false) String status,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        PageQuery pageQuery) {
        StoreLoginUser user = requireStaff();
        return queryService.records(user.getTenantId(), user.getSalespersonId(), null,
            status, null, startDate, endDate, pageQuery);
    }

    @GetMapping("/recoveries")
    public TableDataInfo<StaffCommissionRecovery> recoveries(
        @RequestParam(required = false) String status, PageQuery pageQuery) {
        StoreLoginUser user = requireStaff();
        return queryService.recoveries(user.getTenantId(), user.getSalespersonId(), status, pageQuery);
    }

    @GetMapping("/payouts")
    public TableDataInfo<StaffPayoutOrder> payouts(
        @RequestParam(required = false) String status, PageQuery pageQuery) {
        StoreLoginUser user = requireStaff();
        return queryService.payouts(user.getTenantId(), user.getSalespersonId(), null, status, pageQuery);
    }

    @GetMapping("/binding")
    public R<Map<String, Object>> binding() {
        StoreLoginUser user = requireStaff();
        return R.ok(bindingService.view(user.getTenantId(), user.getSalespersonId()));
    }

    @PostMapping("/bind-wx")
    public R<Void> bindWx(@RequestBody BindWxBody body) {
        StoreLoginUser user = requireStaff();
        if (body == null || body.code() == null) {
            throw new ServiceException("缺少微信登录 code");
        }
        bindingService.bindFromMiniProgram(user.getTenantId(), user.getSalespersonId(),
            body.code(), LocalDateTime.now());
        return R.ok();
    }

    private StoreLoginUser requireStaff() {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STAFF);
        if (user.getSalespersonId() == null) {
            throw new ServiceException("当前账号未关联店员档案，无法查看佣金", 403);
        }
        return user;
    }

    public record BindWxBody(String code) {
    }
}

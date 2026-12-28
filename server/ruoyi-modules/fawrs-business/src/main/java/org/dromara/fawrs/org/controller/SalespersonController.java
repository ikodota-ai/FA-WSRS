package org.dromara.fawrs.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.SalespersonService;
import org.dromara.fawrs.org.service.SalespersonWecomService;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrBody;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.SyncResult;
import org.dromara.fawrs.qrcode.service.WeworkStaffMappingService;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 店员管理（批发商后台）
 */
@RestController
@RequestMapping("/fawrs/org/salesperson")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:store:list")
public class SalespersonController {

    private final SalespersonService salespersonService;
    private final SalespersonWecomService salespersonWecomService;
    private final UserScopeService userScopeService;
    private final StoreMapper storeMapper;
    private final WeworkStaffMappingService staffMappingService;

    /**
     * 门店可见性校验（子账号数据范围；服务层与门店端共用，闸放此处）
     */
    private UserScope checkStoreVisible(Long storeId) {
        Store store = storeMapper.selectById(storeId);
        if (store == null) {
            throw new ServiceException("门店不存在");
        }
        UserScope scope = userScopeService.current();
        userScopeService.checkStoreVisible(scope, store.getMerchantId(), store.getId());
        return scope;
    }

    @GetMapping("/list/{storeId}")
    public R<List<Salesperson>> listByStore(@PathVariable Long storeId) {
        checkStoreVisible(storeId);
        List<Salesperson> list = salespersonService.listByStore(storeId);
        list.forEach(s -> s.setPassword(null));
        return R.ok(list);
    }

    @PostMapping("/{storeId}")
    public R<Void> add(@PathVariable Long storeId, @RequestBody Map<String, String> body) {
        checkStoreVisible(storeId);
        salespersonService.add(storeId, LoginHelper.getTenantId(), body.get("name"), body.get("password"));
        return R.ok();
    }

    @PutMapping("/status/{storeId}/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long storeId, @PathVariable Long id, @PathVariable String status) {
        checkStoreVisible(storeId);
        salespersonService.changeStatus(id, storeId, status);
        return R.ok();
    }

    @PutMapping("/default/{storeId}/{id}")
    public R<Void> setDefault(@PathVariable Long storeId, @PathVariable Long id) {
        checkStoreVisible(storeId);
        salespersonService.setDefault(id, storeId);
        return R.ok();
    }

    @PutMapping("/reset-password/{storeId}/{id}")
    public R<Void> resetPassword(@PathVariable Long storeId, @PathVariable Long id, @RequestBody Map<String, String> body) {
        checkStoreVisible(storeId);
        salespersonService.resetPassword(id, storeId, body.get("password"));
        return R.ok();
    }

    @PutMapping("/profile/{storeId}/{id}")
    public R<Void> updateProfile(@PathVariable Long storeId, @PathVariable Long id,
                                 @RequestBody Map<String, String> body) {
        UserScope scope = checkStoreVisible(storeId);
        if (body.containsKey("mallDistributionId")) {
            salespersonService.updateMallDistribution(LoginHelper.getTenantId(), id, storeId,
                body.get("mallDistributionId"));
        }
        salespersonWecomService.updateManualProfile(LoginHelper.getTenantId(), id, storeId,
            body.get("wecomUserId"), body.get("wecomQrUrl"), scope);
        return R.ok();
    }

    @GetMapping("/wecom-members/{storeId}")
    public R<SyncResult> syncWecomMembers(@PathVariable Long storeId) {
        UserScope scope = checkStoreVisible(storeId);
        return R.ok(staffMappingService.syncMembers(LoginHelper.getTenantId(), scope));
    }

    @PostMapping("/qrcode/{storeId}/{id}")
    public R<QrView> generateStaffQr(@PathVariable Long storeId, @PathVariable Long id,
                                     @RequestBody(required = false) QrBody body) {
        UserScope scope = checkStoreVisible(storeId);
        String tenantId = LoginHelper.getTenantId();
        salespersonWecomService.requireBelonging(tenantId, id, storeId);
        boolean forceRefresh = body != null && Boolean.TRUE.equals(body.forceRefresh());
        return R.ok(staffMappingService.generateQr(tenantId, scope, id, forceRefresh));
    }
}

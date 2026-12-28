package org.dromara.fawrs.qrcode.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.BindBody;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrBody;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.StaffView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.SyncResult;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkConnectionService;
import org.dromara.fawrs.qrcode.service.WeworkStaffMappingService;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 租户级微信凭证（企业侧主账号管理，PRD §18.9；子账号不可见——独立权限位 fawrs:wework:config）
 */
@RestController
@RequestMapping("/fawrs/wework-config")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:wework:config")
public class WeworkConfigController {

    private final TenantWeworkConfigService configService;
    private final WeworkConnectionService connectionService;
    private final WeworkStaffMappingService staffMappingService;
    private final UserScopeService userScopeService;

    /**
     * 凭证详情（脱敏：密钥只回 hasXxx 布尔）
     */
    @GetMapping
    public R<Map<String, Object>> detail() {
        return R.ok(configService.maskedView(LoginHelper.getTenantId()));
    }

    /**
     * 分区保存凭证：section=basic/contact/payout；为空时兼容旧版整表保存。
     */
    @PutMapping
    public R<Void> save(@RequestParam(required = false) String section,
                        @RequestBody WeworkConfigBody body) {
        configService.save(LoginHelper.getTenantId(), body, section);
        return R.ok();
    }

    /**
     * 检测已保存的 corpid/secret 是否可换取 access_token；不返回令牌，不做真实付款。
     */
    @PostMapping("/test-connection")
    public R<Map<String, Object>> testConnection() {
        return R.ok(connectionService.testConnection(LoginHelper.getTenantId()));
    }

    @PostMapping(value = "/pay-cert", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Void> uploadPayCert(@RequestPart("file") MultipartFile file,
                                 @RequestParam("password") String password) {
        configService.uploadPayCert(LoginHelper.getTenantId(), file, password);
        return R.ok();
    }

    @PostMapping("/members/sync")
    public R<SyncResult> syncMembers() {
        return R.ok(staffMappingService.syncMembers(
            LoginHelper.getTenantId(), userScopeService.current()));
    }

    @GetMapping("/staff")
    public R<List<StaffView>> staff(
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) Long merchantId,
        @RequestParam(required = false) Long storeId,
        @RequestParam(defaultValue = "false") boolean unboundOnly) {
        return R.ok(staffMappingService.listStaff(LoginHelper.getTenantId(),
            userScopeService.current(), keyword, merchantId, storeId, unboundOnly));
    }

    @PutMapping("/staff/{salespersonId}/wecom")
    public R<Void> bindStaff(@PathVariable Long salespersonId,
                             @RequestBody(required = false) BindBody body) {
        staffMappingService.bind(LoginHelper.getTenantId(), userScopeService.current(),
            salespersonId, body == null ? null : body.wecomUserid());
        return R.ok();
    }

    @PostMapping("/staff/{salespersonId}/qrcode")
    public R<QrView> staffQr(@PathVariable Long salespersonId,
                             @RequestBody(required = false) QrBody body) {
        boolean forceRefresh = body != null && Boolean.TRUE.equals(body.forceRefresh());
        return R.ok(staffMappingService.generateQr(LoginHelper.getTenantId(),
            userScopeService.current(), salespersonId, forceRefresh));
    }
}

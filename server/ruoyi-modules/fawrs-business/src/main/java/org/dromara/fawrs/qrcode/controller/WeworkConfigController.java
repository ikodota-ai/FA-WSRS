package org.dromara.fawrs.qrcode.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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

    /**
     * 凭证详情（脱敏：密钥只回 hasXxx 布尔）
     */
    @GetMapping
    public R<Map<String, Object>> detail() {
        return R.ok(configService.maskedView(LoginHelper.getTenantId()));
    }

    /**
     * 保存凭证（upsert；corpSecret/apiV3Key 传空保持不变；wework 通道四要素必填）
     */
    @PutMapping
    public R<Void> save(@RequestBody WeworkConfigBody body) {
        configService.save(LoginHelper.getTenantId(), body.provider(), body.corpId(), body.corpSecret(),
            body.mchId(), body.apiV3Key(), body.contactConfigId(), body.contactQrUrl(), body.remark(),
            body.agentId(), body.callbackToken(), body.callbackAesKey());
        return R.ok();
    }

    /**
     * 保存入参（secret 传空=保持不变）
     */
    public record WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                                   String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                                   String agentId, String callbackToken, String callbackAesKey) {
    }
}

package org.dromara.fawrs.platform;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.integration.IntegrationCheckService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 平台总后台·通道切换核查（M7）
 * deploy/channel-check.py 的服务端依赖：逐通道 OK/501/SKIP/FAIL + 原因 + 耗时
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/platform/integration")
@SaCheckPermission("fawrs:platform:config")
public class PlatformIntegrationController {

    private final IntegrationCheckService integrationCheckService;

    /**
     * 逐通道健康检查（phone 可选：短信通道真实实发）
     */
    @GetMapping("/check")
    public R<Map<String, Object>> check(@RequestParam(required = false) String phone,
                                        @RequestParam(required = false) String tenantId) {
        PlatformGuard.requirePlatform();
        List<Map<String, Object>> channels = integrationCheckService.checkAll(phone);
        if (tenantId != null && !tenantId.isBlank()) {
            channels.add(integrationCheckService.checkTenantWework(tenantId));
        }
        long failCount = channels.stream().filter(c -> "FAIL".equals(c.get("status"))).count();
        long notReady = channels.stream().filter(c -> "501".equals(c.get("status"))).count();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("channels", channels);
        data.put("summary", "共 " + channels.size() + " 通道：FAIL " + failCount + " / 未就绪(501) " + notReady);
        return R.ok(data);
    }
}

package org.dromara.fawrs.workbench;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.platform.expiry.TenantExpiryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 业务工作台（批发商后台首页）
 */
@RestController
@RequestMapping("/fawrs/workbench")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:workbench:list")
public class WorkbenchController {

    private final WorkbenchService workbenchService;
    private final TenantExpiryService tenantExpiryService;

    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(workbenchService.stats());
    }

    /**
     * 当前租户到期提醒（M14.1 页头横幅；平台租户/无到期时间返回 remind=false）
     */
    @GetMapping("/notice")
    public R<Map<String, Object>> notice() {
        return R.ok(tenantExpiryService.notice(LoginHelper.getTenantId()));
    }
}

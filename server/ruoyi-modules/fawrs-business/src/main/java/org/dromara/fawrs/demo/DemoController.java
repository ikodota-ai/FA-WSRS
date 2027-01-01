package org.dromara.fawrs.demo;

import lombok.RequiredArgsConstructor;
import cn.dev33.satoken.annotation.SaCheckPermission;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 演示模式信息/手动重置（M13）
 * GET /fawrs/demo/info=当前登录租户演示横幅信息（前端页头提示）；POST /fawrs/platform/demo/reset=平台立即重置
 */
@RestController
@RequiredArgsConstructor
public class DemoController {

    private final DemoModeService demoModeService;
    private final DemoResetService demoResetService;

    /**
     * 当前登录租户的演示信息（横幅；未登录/非演示租户返回 off）
     */
    @GetMapping("/fawrs/demo/info")
    public R<Map<String, Object>> info() {
        Map<String, Object> view = new LinkedHashMap<>();
        String tenantId = currentTenantId();
        boolean readonlyAccount = demoModeService.isReadonlyUser(currentUsername());
        boolean active = readonlyAccount || demoModeService.isDemoActive(tenantId);
        view.put("active", active);
        view.put("mode", readonlyAccount ? "account" : (active ? demoModeService.mode() : DemoModeService.MODE_OFF));
        view.put("resetTime", demoModeService.resetTime());
        if (readonlyAccount) {
            view.put("message", "演示只读账号：平台数据仅供查看（范围：演示企业），修改操作已被禁用");
        } else {
            view.put("message", !active ? "" : (DemoModeService.MODE_READONLY.equals(demoModeService.mode())
                ? "演示环境（只读）：数据仅供查看，修改操作已被禁用"
                : "演示环境：可完整体验操作，数据每日 " + demoModeService.resetTime() + " 自动重置"));
        }
        return R.ok(view);
    }

    /**
     * 平台手动立即重置（演示前整理现场；类级权限在平台端控制器注解体系内，这里显式校验平台身份）
     */
    @PostMapping("/fawrs/platform/demo/reset")
    @SaCheckPermission("fawrs:platform:demoReset")
    public R<Map<String, Object>> manualReset() {
        String tenantId = currentTenantId();
        if (!"000000".equals(tenantId)) {
            return R.fail("仅平台可触发演示重置");
        }
        int done = demoResetService.reset("平台手动 " + LocalDate.now());
        if (done != 1) {
            return R.fail("重置未完成：已有重置任务进行中或种子执行失败，请查看服务日志");
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("reset", done == 1);
        view.put("tenants", demoModeService.demoTenants());
        return R.ok(view);
    }

    private String currentTenantId() {
        try {
            String tenantId = LoginHelper.getTenantId();
            return StringUtils.isBlank(tenantId) ? null : tenantId;
        } catch (Exception e) {
            return null;
        }
    }

    private String currentUsername() {
        try {
            String username = LoginHelper.getUsername();
            return StringUtils.isBlank(username) ? null : username;
        } catch (Exception e) {
            return null;
        }
    }
}

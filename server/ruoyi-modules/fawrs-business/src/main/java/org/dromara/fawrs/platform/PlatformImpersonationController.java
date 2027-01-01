package org.dromara.fawrs.platform;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/fawrs/platform/impersonation")
@RequiredArgsConstructor
public class PlatformImpersonationController {

    private final ImpersonationService impersonationService;

    @SaCheckPermission("fawrs:platform:impersonate")
    @PostMapping("/tenant/{tenantId}/start")
    public R<Map<String, Object>> start(@PathVariable String tenantId,
                                        @RequestBody(required = false) Map<String, String> body) {
        PlatformGuard.requirePlatform();
        String reason = body == null ? null : body.get("reason");
        return R.ok(impersonationService.start(tenantId, reason));
    }

    @GetMapping("/current")
    public R<Map<String, Object>> current() {
        return R.ok(impersonationService.current());
    }

    @PostMapping("/exit")
    public R<Map<String, Object>> exit() {
        return R.ok(impersonationService.exit());
    }
}

package org.dromara.fawrs.platform;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.service.NotifyService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 平台总后台·通知管理（发送记录/失败重发/租户接收人配置）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/platform/notify")
@SaCheckPermission("fawrs:platform:notify")
public class PlatformNotifyController {

    private final NotifyService notifyService;

    /**
     * 发送记录分页（跨租户；可按租户/场景/通道/状态筛选）
     */
    @GetMapping("/page")
    public TableDataInfo<NotifyLog> page(@RequestParam(required = false) String tenantId,
                                         @RequestParam(required = false) String scene,
                                         @RequestParam(required = false) String channel,
                                         @RequestParam(required = false) String status,
                                         PageQuery pageQuery) {
        PlatformGuard.requirePlatform();
        return notifyService.page(tenantId, scene, channel, status, pageQuery);
    }

    /**
     * 失败重发（任意租户）
     */
    @PostMapping("/resend/{logId}")
    public R<Void> resend(@PathVariable Long logId) {
        PlatformGuard.requirePlatform();
        notifyService.resend(logId, null);
        return R.ok();
    }

    /**
     * 查看租户接收人
     */
    @GetMapping("/receiver/{tenantId}")
    public R<TenantNotify> receiver(@PathVariable String tenantId) {
        PlatformGuard.requirePlatform();
        return R.ok(notifyService.receiver(tenantId));
    }

    /**
     * 配置租户接收人（openid/手机号）
     */
    @PutMapping("/receiver/{tenantId}")
    public R<Void> saveReceiver(@PathVariable String tenantId, @RequestBody Map<String, String> body) {
        PlatformGuard.requirePlatform();
        notifyService.saveReceiver(tenantId, body.get("notifyOpenid"), body.get("notifyPhone"));
        return R.ok();
    }
}

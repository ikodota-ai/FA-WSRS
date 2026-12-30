package org.dromara.fawrs.notify.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.service.MpOauthService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 批发商·通知记录（本租户日志/接收人查看/本租户失败重发）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/notify")
@SaCheckPermission("fawrs:notify:list")
public class NotifyController {

    private final NotifyService notifyService;
    private final MpOauthService mpOauthService;

    /**
     * 本租户通知记录分页
     */
    @GetMapping("/page")
    public TableDataInfo<NotifyLog> page(@RequestParam(required = false) String scene,
                                         @RequestParam(required = false) String channel,
                                         @RequestParam(required = false) String status,
                                         PageQuery pageQuery) {
        return notifyService.page(LoginHelper.getTenantId(), scene, channel, status, pageQuery);
    }

    /**
     * 本租户接收人查看（平台配置）
     */
    @GetMapping("/receiver")
    public R<TenantNotify> receiver() {
        return R.ok(notifyService.receiver(LoginHelper.getTenantId()));
    }

    /**
     * 微信 openid 绑定链接（接收人在微信内打开完成静默授权；mock 为 mock:// 链接 + mock-callback 模拟）
     */
    @GetMapping("/oauth-url")
    public R<java.util.Map<String, String>> oauthUrl() {
        return R.ok(java.util.Map.of("url", mpOauthService.buildBindUrl(LoginHelper.getTenantId())));
    }

    /**
     * 本租户失败重发
     */
    @PostMapping("/resend/{logId}")
    public R<Void> resend(@PathVariable Long logId) {
        notifyService.resend(logId, LoginHelper.getTenantId());
        return R.ok();
    }
}

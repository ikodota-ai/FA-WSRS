package org.dromara.fawrs.wechatopen.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.platform.PlatformGuard;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.domain.WechatOpenRelease;
import org.dromara.fawrs.wechatopen.service.BrandService;
import org.dromara.fawrs.wechatopen.service.ReleaseService;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;
import org.dromara.fawrs.scope.PlatformScopeService;

/**
 * 平台总后台·小程序代发（品牌配置/授权托管/代发布流水线）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/platform/wechatopen")
@SaCheckPermission("fawrs:platform:wechatopen")
public class PlatformWechatOpenController {

    private final WechatOpenService wechatOpenService;
    private final BrandService brandService;
    private final ReleaseService releaseService;
    private final PlatformScopeService platformScopeService;
    private final WechatOpenApiClient apiClient;
    private final IntegrationProperties properties;

    /**
     * 平台子账号企业范围校验（全量角色不限制）
     */
    private void checkTenant(String tenantId) {
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
    }

    // ---------- 品牌配置 ----------

    @GetMapping("/brand/{tenantId}")
    public R<TenantBrand> getBrand(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(brandService.get(tenantId));
    }

    @PutMapping("/brand/{tenantId}")
    public R<Void> saveBrand(@PathVariable String tenantId, @RequestBody Map<String, String> body) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        brandService.save(tenantId, body.get("brandName"), body.get("logo"), body.get("themeColor"),
            body.get("mobileTemplate"));
        return R.ok();
    }

    // ---------- 授权托管 ----------

    /**
     * 预授权链接（发给租户扫码）
     */
    @PostMapping("/preauth/{tenantId}")
    public R<Map<String, String>> preAuth(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        String url = wechatOpenService.preAuthUrl(tenantId);
        String preAuthCode = "";
        int idx = url.indexOf("pre_auth_code=");
        if (idx >= 0) {
            int end = url.indexOf('&', idx);
            preAuthCode = url.substring(idx + "pre_auth_code=".length(), end > 0 ? end : url.length());
        }
        return R.ok(Map.of("url", url, "preAuthCode", preAuthCode));
    }

    /**
     * Mock 授权（模拟租户扫码 + 微信回调全流程；仅 mock provider）
     */
    @PostMapping("/mock-authorize/{tenantId}")
    public R<Map<String, Object>> mockAuthorize(@PathVariable String tenantId, @RequestBody Map<String, String> body) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(wechatOpenService.mockAuthorize(tenantId, body.get("preAuthCode")));
    }

    /**
     * 通道模式（前端按 provider 隐藏 mock 入口/展示真实流程提示）
     */
    @GetMapping("/mode")
    public R<Map<String, String>> mode() {
        PlatformGuard.requirePlatform();
        return R.ok(Map.of("provider", wechatOpenService.provider()));
    }

    /**
     * 授权方详情（token 脱敏）
     */
    @GetMapping("/authorizer/{tenantId}")
    public R<Map<String, Object>> authorizer(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(wechatOpenService.authorizerView(tenantId));
    }

    /**
     * 解除授权
     */
    @DeleteMapping("/authorizer/{tenantId}")
    public R<Void> unbind(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        wechatOpenService.unbind(tenantId);
        return R.ok();
    }

    // ---------- 代发布 ----------

    /**
     * ext.json 预览
     */
    @GetMapping("/ext-json/{tenantId}")
    public R<Map<String, String>> extJson(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(Map.of("extJson", releaseService.renderExtJson(tenantId)));
    }

    @PostMapping("/release/commit/{tenantId}")
    public R<WechatOpenRelease> commit(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(releaseService.commitDraft(tenantId));
    }

    @PostMapping("/release/submit-audit/{tenantId}")
    public R<WechatOpenRelease> submitAudit(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(releaseService.submitAudit(tenantId));
    }

    @PostMapping("/release/publish/{tenantId}")
    public R<WechatOpenRelease> publish(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(releaseService.publish(tenantId));
    }

    /**
     * Mock 审核驳回（联调用）
     */
    @PostMapping("/release/reject/{tenantId}")
    public R<WechatOpenRelease> reject(@PathVariable String tenantId, @RequestBody(required = false) Map<String, String> body) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(releaseService.reject(tenantId, body == null ? null : body.get("reason")));
    }

    /**
     * 撤销审核（auditing → draft；真实通道调微信 undocodeaudit）
     */
    @PostMapping("/release/undo-audit/{tenantId}")
    public R<WechatOpenRelease> undoAudit(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(releaseService.undoAudit(tenantId));
    }

    /**
     * 体验版二维码（base64 PNG；仅代发就绪+已提交草稿后可用）
     */
    @GetMapping("/release/qrcode/{tenantId}")
    public R<Map<String, String>> experienceQrcode(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        if (!releaseService.codemgmtReady()) {
            throw new ServiceException("代发真实通道未就绪（Mock 模式无体验码）");
        }
        byte[] png = apiClient.experienceQrcode(wechatOpenService.authorizerAccessToken(tenantId), null);
        return R.ok(Map.of("pngBase64", java.util.Base64.getEncoder().encodeToString(png)));
    }

    /**
     * 审核状态实时查询（真实通道向微信 get_auditstatus；返回 status/reason 原文）
     */
    @GetMapping("/release/audit-status/{tenantId}")
    public R<Map<String, Object>> auditStatus(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        WechatOpenRelease latest = releaseService.current(tenantId);
        if (latest == null || latest.getAuditId() == null) {
            throw new ServiceException("当前无审核单");
        }
        if (!releaseService.codemgmtReady()) {
            return R.ok(Map.of("mode", "mock", "auditId", latest.getAuditId(), "message", "Mock 模式无真实审核状态"));
        }
        cn.hutool.json.JSONObject json = apiClient.getAuditStatus(
            wechatOpenService.authorizerAccessToken(tenantId), Long.valueOf(latest.getAuditId()));
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("mode", "wechat");
        view.put("auditId", latest.getAuditId());
        view.put("status", json.getInt("status"));
        view.put("reason", json.getStr("reason"));
        return R.ok(view);
    }

    /**
     * 平台模板库/草稿箱（component_access_token；模板 ID 配置核对用）
     */
    @GetMapping("/templates")
    public R<Map<String, Object>> templates() {
        PlatformGuard.requirePlatform();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("codemgmtReady", releaseService.codemgmtReady());
        view.put("configuredTemplateId", properties.getMp().getWechat().getTemplateId());
        if (releaseService.codemgmtReady()) {
            view.put("draftList", apiClient.getTemplateDraftList().get("draft_list"));
            view.put("templateList", apiClient.getTemplateList().get("template_list"));
        }
        return R.ok(view);
    }

    @GetMapping("/release/current/{tenantId}")
    public R<WechatOpenRelease> current(@PathVariable String tenantId) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return R.ok(releaseService.current(tenantId));
    }

    @GetMapping("/release/history/{tenantId}")
    public TableDataInfo<WechatOpenRelease> history(@PathVariable String tenantId, PageQuery pageQuery) {
        checkTenant(tenantId);
        PlatformGuard.requirePlatform();
        return releaseService.history(tenantId, pageQuery);
    }
}

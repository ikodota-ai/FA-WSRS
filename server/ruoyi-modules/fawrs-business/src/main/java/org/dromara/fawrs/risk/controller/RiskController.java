package org.dromara.fawrs.risk.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.ServletUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.service.RiskAlertService;
import org.dromara.fawrs.risk.service.RiskConfigService;
import org.dromara.fawrs.risk.service.RiskQueryService;
import org.dromara.fawrs.risk.service.RiskRecipientService;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/fawrs/risk")
@RequiredArgsConstructor
public class RiskController {

    private final RiskConfigService configService;
    private final RiskRecipientService recipientService;
    private final RiskQueryService queryService;
    private final RiskAlertService alertService;
    private final UserScopeService userScopeService;

    @SaCheckPermission("fawrs:risk:config")
    @GetMapping("/config")
    public R<QrcodeRiskConfig> config() {
        requireEnterpriseScope();
        return R.ok(configService.get(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:risk:config")
    @PutMapping("/config")
    public R<QrcodeRiskConfig> saveConfig(@RequestBody QrcodeRiskConfig body) {
        requireEnterpriseScope();
        return R.ok(configService.save(LoginHelper.getTenantId(), body));
    }

    @SaCheckPermission("fawrs:risk:recipient")
    @GetMapping("/principals")
    public R<List<NotifyDirectoryService.ResolvedPrincipal>> principals(
        @RequestParam(required = false) String keyword) {
        requireEnterpriseScope();
        return R.ok(recipientService.internalPrincipalOptions(LoginHelper.getTenantId(), keyword));
    }

    @SaCheckPermission("fawrs:risk:recipient")
    @GetMapping("/recipients")
    public R<List<QrcodeRiskRecipient>> recipients() {
        requireEnterpriseScope();
        return R.ok(recipientService.list(LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:risk:recipient")
    @PostMapping("/recipients")
    public R<QrcodeRiskRecipient> saveRecipient(@RequestBody QrcodeRiskRecipient body) {
        requireEnterpriseScope();
        return R.ok(recipientService.save(LoginHelper.getTenantId(), body));
    }

    @SaCheckPermission("fawrs:risk:recipient")
    @DeleteMapping("/recipients/{id}")
    public R<Void> deleteRecipient(@PathVariable Long id) {
        requireEnterpriseScope();
        recipientService.delete(LoginHelper.getTenantId(), id);
        return R.ok();
    }

    @SaCheckPermission("fawrs:risk:list")
    @GetMapping("/alerts")
    public TableDataInfo<QrcodeRiskAlert> alerts(
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String startDate,
        @RequestParam(required = false) String endDate,
        PageQuery pageQuery) {
        return queryService.page(LoginHelper.getTenantId(), type, status, keyword,
            startDate, endDate, pageQuery);
    }

    @SaCheckPermission("fawrs:risk:list")
    @GetMapping("/alerts/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(queryService.detail(id, LoginHelper.getTenantId()));
    }

    @SaCheckPermission("fawrs:risk:handle")
    @PostMapping("/alerts/{id}/release")
    public R<Void> release(@PathVariable Long id, @RequestBody ReleaseBody body,
                           HttpServletRequest request) {
        String tenantId = LoginHelper.getTenantId();
        queryService.checkCanHandle(id, tenantId);
        alertService.releaseByAdmin(id, tenantId, body == null ? null : body.reason(),
            LoginHelper.getUserId(), LoginHelper.getUsername(), ServletUtils.getClientIP(),
            request.getHeader("User-Agent"), LocalDateTime.now());
        return R.ok();
    }

    @SaCheckPermission("fawrs:risk:handle")
    @PostMapping("/alerts/{id}/link")
    public R<Map<String, String>> link(@PathVariable Long id) {
        String tenantId = LoginHelper.getTenantId();
        queryService.checkCanHandle(id, tenantId);
        String token = alertService.issueLink(id, tenantId, LocalDateTime.now());
        return R.ok(Map.of("path", "/fawrs/risk/handle/" + token));
    }

    @GetMapping(value = "/handle/{token}", produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String handlePage(@PathVariable String token, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Robots-Tag", "noindex, nofollow");
        return RiskHandlePage.HTML;
    }

    @GetMapping("/handle/{token}/detail")
    public R<Map<String, Object>> handleDetail(@PathVariable String token,
                                               HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return R.ok(queryService.publicDetail(token));
    }

    @PostMapping("/handle/{token}")
    public R<Void> handleRelease(@PathVariable String token,
                                 @RequestBody(required = false) ReleaseBody body,
                                 HttpServletRequest request) {
        alertService.releaseByToken(token, body == null ? null : body.reason(),
            ServletUtils.getClientIP(), request.getHeader("User-Agent"), LocalDateTime.now());
        return R.ok();
    }

    private void requireEnterpriseScope() {
        if (!userScopeService.current().all()) {
            throw new ServiceException("风险规则和负责人为企业级配置，需要全部商家数据权限", 403);
        }
    }

    public record ReleaseBody(String reason) {
    }
}

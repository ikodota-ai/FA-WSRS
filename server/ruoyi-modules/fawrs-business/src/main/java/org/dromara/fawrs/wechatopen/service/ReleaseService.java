package org.dromara.fawrs.wechatopen.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.domain.WechatOpenRelease;
import org.dromara.fawrs.wechatopen.domain.TenantBrand;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenReleaseMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 小程序代发布流水线：品牌配置 → ext.json 渲染 → 模板上传代码 → 提交审核 → 发布
 * codemgmtReady（provider=wechat 且 templateId 已配）→ 真实代码管理 API；仅显式启用的 Mock 通道使用模拟状态机
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReleaseService {

    private static final String DEFAULT_API_BASE = "https://api.fawrs.example.com";
    private static final String MOCK_TEMPLATE_ID = "MOCK-TPL-0001";

    private final WechatOpenReleaseMapper releaseMapper;
    private final WechatOpenService wechatOpenService;
    private final BrandService brandService;
    private final WechatOpenApiClient apiClient;
    private final org.dromara.fawrs.integration.IntegrationProperties properties;

    /**
     * 代发代码管理就绪：真实通道 + 模板 ID 已配（租户授权在 requireAuthorized 判定）
     */
    public boolean codemgmtReady() {
        return "wechat".equals(wechatOpenService.provider())
            && StringUtils.isNotBlank(properties.getMp().getWechat().getTemplateId());
    }

    private String templateId() {
        return codemgmtReady() ? properties.getMp().getWechat().getTemplateId() : MOCK_TEMPLATE_ID;
    }

    private String releaseApiBase() {
        String base = properties.getMp().getWechat().getReleaseApiBase();
        return StringUtils.isBlank(base) ? DEFAULT_API_BASE : base;
    }

    private String templateDesc(String version) {
        String desc = properties.getMp().getWechat().getTemplateDesc();
        return StringUtils.isBlank(desc) ? "门店端 " + version : desc.replace("{version}", version);
    }

    /**
     * ext.json 渲染（品牌 + 授权方 appid → 代发配置；纯函数可单测）
     */
    public String renderExtJson(String tenantId) {
        requireReleaseApiBaseForRealProvider();
        WechatOpenAuthorizer authorizer = wechatOpenService.requireAuthorized(tenantId);
        TenantBrand brand = brandService.get(tenantId);
        if (brand == null || StringUtils.isBlank(brand.getBrandName())) {
            throw new ServiceException("租户品牌未配置，请先在小程序代发页维护品牌名称/Logo/主题色");
        }
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"extAppid\": \"").append(authorizer.getAuthorizerAppid()).append("\",\n");
        json.append("  \"ext\": {\n");
        json.append("    \"tenantId\": \"").append(tenantId).append("\",\n");
        json.append("    \"brandName\": \"").append(escape(brand.getBrandName())).append("\",\n");
        json.append("    \"logo\": \"").append(escape(brand.getLogo() == null ? "" : brand.getLogo())).append("\",\n");
        json.append("    \"themeColor\": \"").append(escape(brand.getThemeColor() == null ? "#409EFF" : brand.getThemeColor())).append("\",\n");
        json.append("    \"apiBase\": \"").append(releaseApiBase()).append("\"\n");
        json.append("  }\n");
        json.append("}");
        return json.toString();
    }

    /**
     * 提交草稿（模板库模板 + ext.json → 草稿箱；生成新版本号）
     */
    public WechatOpenRelease commitDraft(String tenantId) {
        requirePipelineReady();
        String extJson = renderExtJson(tenantId);
        return TenantHelper.ignore(() -> {
            WechatOpenRelease latest = latestRelease(tenantId);
            if (latest != null && WechatOpenRelease.STATUS_AUDITING.equals(latest.getStatus())) {
                throw new ServiceException("当前有审核中的版本，请先等待审核结果或撤销");
            }
            WechatOpenRelease row = new WechatOpenRelease();
            row.setTenantId(tenantId);
            row.setTemplateId(templateId());
            row.setVersion(nextVersion(latest));
            if (codemgmtReady()) {
                apiClient.commitCode(wechatOpenService.authorizerAccessToken(tenantId),
                    row.getTemplateId(), extJson, row.getVersion(), templateDesc(row.getVersion()));
                row.setDraftId("REAL-" + row.getVersion());
            } else {
                row.setDraftId("MOCK-DRAFT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
            }
            row.setStatus(WechatOpenRelease.STATUS_DRAFT);
            row.setExtJson(extJson);
            row.setCreateTime(LocalDateTime.now());
            releaseMapper.insert(row);
            log.info("[WECHAT-OPEN-RELEASE] 草稿已提交 tenant={} version={} draft={}", tenantId, row.getVersion(), row.getDraftId());
            return row;
        });
    }

    /**
     * 提交审核（draft/rejected → auditing）
     */
    public WechatOpenRelease submitAudit(String tenantId) {
        requirePipelineReady();
        return TenantHelper.ignore(() -> {
            WechatOpenRelease latest = requireLatest(tenantId);
            if (!WechatOpenRelease.STATUS_DRAFT.equals(latest.getStatus())
                && !WechatOpenRelease.STATUS_REJECTED.equals(latest.getStatus())) {
                throw new ServiceException("仅草稿/已驳回状态可提交审核（当前：" + latest.getStatus() + "）");
            }
            if (codemgmtReady()) {
                Long auditid = apiClient.submitAudit(wechatOpenService.authorizerAccessToken(tenantId), buildAuditItems(tenantId));
                latest.setAuditId(String.valueOf(auditid));
            } else {
                latest.setAuditId("MOCK-AUDIT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
            }
            latest.setStatus(WechatOpenRelease.STATUS_AUDITING);
            latest.setUpdateTime(LocalDateTime.now());
            releaseMapper.updateById(latest);
            log.info("[WECHAT-OPEN-RELEASE] 已提交审核 tenant={} auditId={}", tenantId, latest.getAuditId());
            return latest;
        });
    }

    /**
     * 发布（auditing → released；真实流程由微信审核通过回调驱动，Mock 直接放行）
     */
    public WechatOpenRelease publish(String tenantId) {
        requirePipelineReady();
        return TenantHelper.ignore(() -> {
            WechatOpenRelease latest = requireLatest(tenantId);
            if (!WechatOpenRelease.STATUS_AUDITING.equals(latest.getStatus())) {
                throw new ServiceException("仅审核中状态可发布（当前：" + latest.getStatus() + "）");
            }
            if (codemgmtReady()) {
                String token = wechatOpenService.authorizerAccessToken(tenantId);
                if (StringUtils.isBlank(latest.getAuditId())) {
                    throw new ServiceException("当前版本缺少微信审核单 ID，不能发布");
                }
                cn.hutool.json.JSONObject audit = apiClient.getAuditStatus(token, Long.valueOf(latest.getAuditId()));
                Integer auditStatus = audit.getInt("status");
                if (auditStatus == null || auditStatus != 0) {
                    String reason = audit.getStr("reason");
                    throw new ServiceException("微信审核尚未通过（status=" + auditStatus + "），不能发布"
                        + (StringUtils.isBlank(reason) ? "" : "：" + reason));
                }
                apiClient.release(token);
            }
            latest.setStatus(WechatOpenRelease.STATUS_RELEASED);
            latest.setReleaseTime(LocalDateTime.now());
            latest.setUpdateTime(LocalDateTime.now());
            releaseMapper.updateById(latest);
            log.info("[WECHAT-OPEN-RELEASE] 已发布 tenant={} version={}", tenantId, latest.getVersion());
            return latest;
        });
    }

    /**
     * 审核驳回注入（联调/测试；auditing → rejected）
     */
    public WechatOpenRelease reject(String tenantId, String reason) {
        if ("wechat".equals(wechatOpenService.provider())) {
            throw new ServiceException("真实微信通道不支持人工注入审核驳回，请以微信审核结果为准", 501);
        }
        requirePipelineReady();
        return TenantHelper.ignore(() -> {
            WechatOpenRelease latest = requireLatest(tenantId);
            if (!WechatOpenRelease.STATUS_AUDITING.equals(latest.getStatus())) {
                throw new ServiceException("仅审核中状态可驳回（当前：" + latest.getStatus() + "）");
            }
            latest.setStatus(WechatOpenRelease.STATUS_REJECTED);
            latest.setRejectReason(StringUtils.blankToDefault(reason, "Mock 驳回：类目资质待补充"));
            latest.setUpdateTime(LocalDateTime.now());
            releaseMapper.updateById(latest);
            log.info("[WECHAT-OPEN-RELEASE] 已驳回 tenant={} reason={}", tenantId, latest.getRejectReason());
            return latest;
        });
    }

    /**
     * 撤销审核（auditing → draft；真实通道调 undocodeaudit，微信限制每月 1 次/每天 1 次）
     */
    public WechatOpenRelease undoAudit(String tenantId) {
        requirePipelineReady();
        return TenantHelper.ignore(() -> {
            WechatOpenRelease latest = requireLatest(tenantId);
            if (!WechatOpenRelease.STATUS_AUDITING.equals(latest.getStatus())) {
                throw new ServiceException("仅审核中状态可撤销（当前：" + latest.getStatus() + "）");
            }
            if (codemgmtReady()) {
                apiClient.undoCodeAudit(wechatOpenService.authorizerAccessToken(tenantId));
            }
            latest.setStatus(WechatOpenRelease.STATUS_DRAFT);
            latest.setAuditId(null);
            latest.setUpdateTime(LocalDateTime.now());
            releaseMapper.updateById(latest);
            log.info("[WECHAT-OPEN-RELEASE] 审核已撤销 tenant={} version={}", tenantId, latest.getVersion());
            return latest;
        });
    }

    /**
     * 审核结果事件（授权方推送 weapp_audit_success/fail → 按 appid 定位租户 auditing 单）
     * success：autoRelease 且就绪 → 自动发布，否则保持 auditing 待人工发布；fail：→ rejected 带原因
     */
    public void handleAuditEvent(String authorizerAppid, boolean success, String reason) {
        WechatOpenAuthorizer authorizer = TenantHelper.ignore(() -> wechatOpenService.findByAppid(authorizerAppid));
        if (authorizer == null) {
            log.warn("[WECHAT-OPEN-RELEASE] 审核事件未匹配授权方 appid={} success={}", authorizerAppid, success);
            return;
        }
        String tenantId = authorizer.getTenantId();
        TenantHelper.ignore(() -> {
            WechatOpenRelease latest = latestRelease(tenantId);
            if (latest == null || !WechatOpenRelease.STATUS_AUDITING.equals(latest.getStatus())) {
                log.warn("[WECHAT-OPEN-RELEASE] 审核事件无 auditing 单 tenant={} success={}", tenantId, success);
                return null;
            }
            if (success) {
                if (properties.getMp().getWechat().isAutoRelease() && codemgmtReady()) {
                    apiClient.release(wechatOpenService.authorizerAccessToken(tenantId));
                    latest.setStatus(WechatOpenRelease.STATUS_RELEASED);
                    latest.setReleaseTime(LocalDateTime.now());
                    log.info("[WECHAT-OPEN-RELEASE] 审核通过自动发布 tenant={} version={}", tenantId, latest.getVersion());
                } else {
                    log.info("[WECHAT-OPEN-RELEASE] 审核通过待发布 tenant={} auditId={}", tenantId, latest.getAuditId());
                }
            } else {
                latest.setStatus(WechatOpenRelease.STATUS_REJECTED);
                latest.setRejectReason(StringUtils.blankToDefault(reason, "微信审核驳回（详见小程序后台）"));
                log.info("[WECHAT-OPEN-RELEASE] 审核驳回 tenant={} reason={}", tenantId, latest.getRejectReason());
            }
            latest.setUpdateTime(LocalDateTime.now());
            releaseMapper.updateById(latest);
            return null;
        });
    }

    /**
     * submit_audit item_list 组装：已设页面取首页（get_page），类目尝试取第一项（get_category 容错）
     */
    private java.util.List<java.util.Map<String, Object>> buildAuditItems(String tenantId) {
        String token = wechatOpenService.authorizerAccessToken(tenantId);
        String address = "pages/index/index";
        try {
            cn.hutool.json.JSONObject pages = apiClient.getPage(token);
            cn.hutool.json.JSONArray list = pages.getJSONArray("page_list");
            if (list != null && !list.isEmpty()) {
                address = list.getStr(0);
            }
        } catch (Exception e) {
            log.warn("[WECHAT-OPEN-RELEASE] get_page 失败用默认首页：{}", e.getMessage());
        }
        java.util.Map<String, Object> item = new java.util.LinkedHashMap<>();
        item.put("address", address);
        item.put("title", "首页");
        item.put("tag", "门店 销售");
        try {
            cn.hutool.json.JSONObject category = apiClient.getCategory(token);
            cn.hutool.json.JSONArray list = category.getJSONArray("category_list");
            if (list != null && !list.isEmpty()) {
                cn.hutool.json.JSONObject first = list.getJSONObject(0);
                item.put("first_id", first.getInt("first_id"));
                item.put("first_class", first.getStr("first_name"));
                item.put("second_id", first.getInt("second_id"));
                item.put("second_class", first.getStr("second_name"));
            }
        } catch (Exception e) {
            log.warn("[WECHAT-OPEN-RELEASE] get_category 失败仅页面项提审：{}", e.getMessage());
        }
        return java.util.List.of(item);
    }

    /**
     * 当前最新发布单
     */
    public WechatOpenRelease current(String tenantId) {
        return TenantHelper.ignore(() -> latestRelease(tenantId));
    }

    /**
     * 发布历史分页
     */
    public TableDataInfo<WechatOpenRelease> history(String tenantId, PageQuery pageQuery) {
        return TenantHelper.ignore(() -> {
            Page<WechatOpenRelease> page = releaseMapper.selectPage(pageQuery.build(),
                new LambdaQueryWrapper<WechatOpenRelease>()
                    .eq(WechatOpenRelease::getTenantId, tenantId)
                    .orderByDesc(WechatOpenRelease::getId));
            return TableDataInfo.build(page);
        });
    }

    private WechatOpenRelease latestRelease(String tenantId) {
        return releaseMapper.selectOne(new LambdaQueryWrapper<WechatOpenRelease>()
            .eq(WechatOpenRelease::getTenantId, tenantId)
            .orderByDesc(WechatOpenRelease::getId)
            .last("limit 1"));
    }

    private WechatOpenRelease requireLatest(String tenantId) {
        WechatOpenRelease latest = latestRelease(tenantId);
        if (latest == null) {
            throw new ServiceException("尚未提交草稿，请先提交草稿");
        }
        return latest;
    }

    private void requirePipelineReady() {
        String provider = wechatOpenService.provider();
        if ("wechat".equals(provider)) {
            if (StringUtils.isBlank(properties.getMp().getWechat().getTemplateId())) {
                throw new ServiceException("第三方平台代发 templateId 未配置，请先在平台模板库添加模板并配置 FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_ID", 501);
            }
            requireReleaseApiBaseForRealProvider();
            return;
        }
        if ("mock".equals(provider)) {
            if (!properties.isWechatMockAllowed()) {
                throw new ServiceException("微信小程序代发演示通道已禁用，请配置真实第三方平台凭证", 501);
            }
            return;
        }
        throw new ServiceException("微信第三方平台通道已关闭（provider=" + provider + "）", 501);
    }

    private void requireReleaseApiBaseForRealProvider() {
        if (!"wechat".equals(wechatOpenService.provider())) {
            return;
        }
        String base = properties.getMp().getWechat().getReleaseApiBase();
        if (StringUtils.isBlank(base) || DEFAULT_API_BASE.equals(base)) {
            throw new ServiceException("代发 releaseApiBase 未配置为真实 HTTPS 域名，请设置 FAWRS_INTEGRATION_MP_WECHAT_RELEASE_API_BASE", 501);
        }
    }

    /**
     * 版本号递增（1.0.0 起步，末位 +1）
     */
    private String nextVersion(WechatOpenRelease latest) {
        if (latest == null || StringUtils.isBlank(latest.getVersion())) {
            return "1.0.0";
        }
        String[] parts = latest.getVersion().split("\\.");
        int patch = parts.length == 3 ? Integer.parseInt(parts[2]) + 1 : 1;
        return parts[0] + "." + parts[1] + "." + patch;
    }

    private String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

package org.dromara.fawrs.erp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.erp.domain.ErpSyncLog;
import org.dromara.fawrs.erp.domain.TenantErpConfig;
import org.dromara.fawrs.erp.mapper.ErpSyncLogMapper;
import org.dromara.fawrs.erp.service.ErpConfigService;
import org.dromara.fawrs.erp.service.ErpGateway;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.sales.service.ErpPushService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 批发商后台·ERP 对接（配置 → 测试 → 启用 三步引导 + 同步日志 + 手动重推 + 接口文档下载）
 * 仅操作当前登录租户自己的配置与日志
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/erp")
@SaCheckPermission("fawrs:erp:config")
public class ErpController {

    private final ErpConfigService erpConfigService;
    private final ErpGateway erpGateway;
    private final ErpPushService erpPushService;
    private final ErpSyncLogMapper erpSyncLogMapper;

    /**
     * 查询本租户 ERP 配置（AppSecret 脱敏：只回是否已设置）
     */
    @GetMapping("/config")
    public R<Map<String, Object>> getConfig() {
        String tenantId = LoginHelper.getTenantId();
        TenantErpConfig config = erpConfigService.getByTenant(tenantId);
        Map<String, Object> data = new LinkedHashMap<>();
        if (config == null) {
            data.put("erpType", "http");
            data.put("baseUrl", "");
            data.put("appKey", "");
            data.put("appSecretSet", false);
            data.put("status", "1");
            data.put("remark", "");
            data.put("lastTestTime", null);
        } else {
            data.put("erpType", config.getErpType());
            data.put("baseUrl", config.getBaseUrl());
            data.put("appKey", config.getAppKey());
            data.put("appSecretSet", config.getAppSecretEnc() != null && !config.getAppSecretEnc().isBlank());
            data.put("status", config.getStatus());
            data.put("remark", config.getRemark());
            data.put("lastTestTime", config.getLastTestTime());
        }
        return R.ok(data);
    }

    /**
     * 保存配置（appSecret 留空 = 保持不变）
     */
    @PutMapping("/config")
    public R<Void> saveConfig(@RequestBody Map<String, String> body) {
        String tenantId = LoginHelper.getTenantId();
        erpConfigService.save(tenantId, body.get("erpType"), body.get("baseUrl"), body.get("appKey"),
            body.get("appSecret"), body.get("status"), body.get("remark"));
        return R.ok();
    }

    /**
     * 测试商品查询（配置 → 测试 引导第二步；成功记录 lastTestTime）
     */
    @PostMapping("/test")
    public R<Map<String, Object>> testQuery(@RequestBody Map<String, String> body) {
        String tenantId = LoginHelper.getTenantId();
        String barcode = body.get("barcode");
        if (barcode == null || barcode.isBlank()) {
            throw new ServiceException("请输入测试条码");
        }
        ErpClient client = erpGateway.clientFor(tenantId);
        if (client == null) {
            throw new ServiceException("ERP 适配器不可用（全局关闭或本租户未启用/配置不全）");
        }
        TenantErpConfig config = erpConfigService.getByTenant(tenantId);
        Map<String, Object> data = new LinkedHashMap<>();
        try {
            ErpClient.ErpProduct product = client.fetchProductByBarcode(barcode.trim());
            if (config != null) {
                erpConfigService.markTested(config.getId());
            }
            data.put("found", product != null);
            data.put("product", product);
            return R.ok(data);
        } catch (Exception e) {
            throw new ServiceException("ERP 测试查询失败：" + e.getMessage());
        }
    }

    /**
     * 同步日志分页（本租户）
     */
    @GetMapping("/sync/page")
    public TableDataInfo<ErpSyncLog> syncPage(@RequestParam(value = "status", required = false) String status,
                                              @RequestParam(value = "docType", required = false) String docType,
                                              PageQuery pageQuery) {
        String tenantId = LoginHelper.getTenantId();
        Page<ErpSyncLog> page = TenantHelper.ignore(() ->
            erpSyncLogMapper.selectPage(pageQuery.build(), new LambdaQueryWrapper<ErpSyncLog>()
                .eq(ErpSyncLog::getTenantId, tenantId)
                .eq(status != null && !status.isBlank(), ErpSyncLog::getStatus, status)
                .eq(docType != null && !docType.isBlank(), ErpSyncLog::getDocType, docType)
                .orderByDesc(ErpSyncLog::getId)));
        return TableDataInfo.build(page);
    }

    /**
     * 手动重推（仅本租户日志）
     */
    @PostMapping("/sync/re-push/{id}")
    public R<Void> rePush(@PathVariable("id") Long id) {
        String tenantId = LoginHelper.getTenantId();
        ErpSyncLog syncLog = TenantHelper.ignore(() -> erpSyncLogMapper.selectById(id));
        if (syncLog == null || !tenantId.equals(syncLog.getTenantId())) {
            throw new ServiceException("同步日志不存在");
        }
        if ("success".equals(syncLog.getStatus())) {
            throw new ServiceException("该日志已推送成功，无需重推");
        }
        erpPushService.rePush(id);
        return R.ok();
    }

    /**
     * 下载《ERP 对接标准接口文档》（Markdown）
     */
    @GetMapping("/doc")
    public ResponseEntity<byte[]> downloadDoc() throws Exception {
        ClassPathResource resource = new ClassPathResource("erp/standard-api.md");
        byte[] content = resource.getInputStream().readAllBytes();
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode("ERP对接标准接口文档.md", StandardCharsets.UTF_8))
            .contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
            .body(content);
    }
}

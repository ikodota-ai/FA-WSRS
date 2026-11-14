package org.dromara.fawrs.erp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.erp.domain.TenantErpConfig;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.integration.erp.DemoErpClient;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.integration.erp.GjpErpClient;
import org.dromara.fawrs.integration.erp.HttpJsonErpClient;
import org.dromara.fawrs.integration.erp.KingdeeErpClient;
import org.dromara.fawrs.integration.erp.YonyouErpClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * ERP 网关门面：按租户解析可用适配器（PRD §8.1 可插拔）
 * 解析顺序：全局开关 disabled → 无；租户配置启用 → 按 erp_type
 * （demo 进程内演示 / http 通用 HTTP JSON / gjp 管家婆 / yonyou 用友 / kingdee 金蝶）；
 * 租户无配置 → 全局默认（demo=进程内演示厂商，保持开发期开箱即用）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ErpGateway {

    private final ErpConfigService erpConfigService;
    private final IntegrationProperties integrationProperties;
    private final ObjectProvider<DemoErpClient> demoErpClientProvider;

    /**
     * 解析租户可用 ERP 客户端；不可用（全局关闭/租户停用/http 配置不全）返回 null（调用方跳过，不阻塞业务）
     */
    public ErpClient clientFor(String tenantId) {
        if ("disabled".equals(integrationProperties.getErp().getProvider())) {
            return null;
        }
        TenantErpConfig config = erpConfigService.getByTenant(tenantId);
        if (config == null) {
            return demoErpClientProvider.getIfAvailable();
        }
        if (!"0".equals(config.getStatus())) {
            return null;
        }
        if ("demo".equals(config.getErpType())) {
            return demoErpClientProvider.getIfAvailable();
        }
        if (config.getBaseUrl() == null || config.getBaseUrl().isBlank()
            || config.getAppKey() == null || config.getAppKey().isBlank()) {
            log.warn("[ERP] 租户 {} {} 适配器配置不全（baseUrl/appKey），跳过", tenantId, config.getErpType());
            return null;
        }
        String appSecret = erpConfigService.decryptSecret(config);
        if (appSecret.isBlank()) {
            log.warn("[ERP] 租户 {} 未配置 AppSecret，跳过", tenantId);
            return null;
        }
        if ("gjp".equals(config.getErpType())) {
            return new GjpErpClient(config.getBaseUrl(), config.getAppKey(), appSecret);
        }
        if ("yonyou".equals(config.getErpType())) {
            return new YonyouErpClient(config.getBaseUrl(), config.getAppKey(), appSecret);
        }
        if ("kingdee".equals(config.getErpType())) {
            return new KingdeeErpClient(config.getBaseUrl(), config.getAppKey(), appSecret);
        }
        return new HttpJsonErpClient(config.getBaseUrl(), config.getAppKey(), appSecret);
    }
}

package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 企微基础凭证只读预检；不验证客户联系、OpenID 转换、回调或资金权限。
 */
@Service
@RequiredArgsConstructor
public class WeworkConnectionService {

    private final TenantWeworkConfigService configService;
    private final WeworkApiClient apiClient;

    public Map<String, Object> testConnection(String tenantId) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (config == null || !configService.supportsWeworkIdentity(config)) {
            throw new ServiceException("请先保存真实企业微信通道（wework 或 wx_transfer）", 501);
        }
        if (StringUtils.isBlank(config.getCorpId()) || StringUtils.isBlank(config.getCorpSecretEnc())) {
            throw new ServiceException("企业微信 corpid 或应用 secret 未配置", 501);
        }
        apiClient.accessToken(config, true);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("connected", true);
        result.put("check", "access_token");
        result.put("message", "企微基础凭证有效；该结果不代表客户联系、openid 转换、回调或商家转账权限已开通");
        return result;
    }
}

package org.dromara.fawrs.platform;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.billing.domain.FawrsPlatformConfig;
import org.dromara.fawrs.billing.mapper.FawrsPlatformConfigMapper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.integration.mp.MpPlatformService;
import org.dromara.fawrs.integration.ocr.OcrService;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.integration.sms.SmsService;
import org.dromara.fawrs.integration.storage.FileStorage;
import org.dromara.fawrs.qrcode.service.QrcodeClaimConfigService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 平台配置中心（总后台）：
 * ① 平台配置键值（计费默认值/阈值范围等，可编辑）
 * ② 第三方集成状态（凭证留空/Mock 状态，只读看板；凭证与开关走 application.yml，重启生效）
 */
@RestController
@RequestMapping("/fawrs/platform/config")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:platform:config")
public class PlatformConfigController {

    private final FawrsPlatformConfigMapper platformConfigMapper;
    private final IntegrationProperties properties;
    private final ObjectProvider<OcrService> ocrService;
    private final ObjectProvider<SmsService> smsService;
    private final ObjectProvider<PayService> payService;
    private final ObjectProvider<MpPlatformService> mpPlatformService;
    private final ObjectProvider<ErpClient> erpClient;
    private final ObjectProvider<FileStorage> fileStorage;
    private final QrcodeClaimConfigService claimConfigService;

    /**
     * 配置总览：键值配置 + 集成状态
     */
    @GetMapping
    public R<Map<String, Object>> overview() {
        PlatformGuard.requirePlatform();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("configs", platformConfigMapper.selectList(null));
        result.put("integrations", integrations());
        return R.ok(result);
    }

    /**
     * 保存配置项（upsert）
     */
    @PutMapping("/{key}")
    public R<Void> save(@PathVariable String key, @RequestBody Map<String, String> body) {
        PlatformGuard.requirePlatform();
        String value = body.get("value");
        if (StringUtils.isBlank(key) || value == null) {
            throw new ServiceException("配置键/值不能为空");
        }
        claimConfigService.validatePlatformValue(key, value);
        value = value.trim();
        FawrsPlatformConfig config = platformConfigMapper.selectById(key);
        if (config == null) {
            config = new FawrsPlatformConfig();
            config.setConfigKey(key);
            config.setConfigValue(value);
            config.setRemark(body.get("remark"));
            config.setUpdateTime(LocalDateTime.now());
            platformConfigMapper.insert(config);
        } else {
            config.setConfigValue(value);
            if (body.get("remark") != null) {
                config.setRemark(body.get("remark"));
            }
            config.setUpdateTime(LocalDateTime.now());
            platformConfigMapper.updateById(config);
        }
        return R.ok();
    }

    private Map<String, Object> integrations() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ocr", domain(properties.getOcr().getProvider(), ocrService));
        result.put("sms", domain(properties.getSms().getProvider(), smsService));
        result.put("pay", domain(properties.getPay().getProvider(), payService));
        result.put("mp", domain(properties.getMp().getProvider(), mpPlatformService));
        result.put("erp", domain(properties.getErp().getProvider(), erpClient));
        result.put("storage", domain(properties.getStorage().getProvider(), fileStorage));
        return result;
    }

    private Map<String, Object> domain(String provider, ObjectProvider<?> bean) {
        Object impl = bean.getIfAvailable();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("provider", provider);
        info.put("available", impl != null);
        info.put("impl", impl == null ? "无可用实现" : impl.getClass().getSimpleName());
        return info;
    }
}

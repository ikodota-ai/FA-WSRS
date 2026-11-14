package org.dromara.fawrs.integration;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.integration.mp.MpPlatformService;
import org.dromara.fawrs.integration.ocr.OcrService;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.integration.sms.SmsService;
import org.dromara.fawrs.integration.storage.FileStorage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 第三方集成状态（平台后台；核对各域当前实现：mock/disabled/真实厂商）
 */
@RestController
@RequestMapping("/fawrs/integration")
@RequiredArgsConstructor
public class IntegrationStatusController {

    private final IntegrationProperties properties;
    private final ObjectProvider<OcrService> ocrService;
    private final ObjectProvider<SmsService> smsService;
    private final ObjectProvider<PayService> payService;
    private final ObjectProvider<MpPlatformService> mpPlatformService;
    private final ObjectProvider<ErpClient> erpClient;
    private final ObjectProvider<FileStorage> fileStorage;

    @GetMapping("/status")
    public R<Map<String, Object>> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ocr", domain(properties.getOcr().getProvider(), ocrService));
        result.put("sms", domain(properties.getSms().getProvider(), smsService));
        result.put("pay", domain(properties.getPay().getProvider(), payService));
        result.put("mp", domain(properties.getMp().getProvider(), mpPlatformService));
        result.put("erp", domain(properties.getErp().getProvider(), erpClient));
        result.put("storage", domain(properties.getStorage().getProvider(), fileStorage));
        return R.ok(result);
    }

    private Map<String, Object> domain(String provider, ObjectProvider<?> bean) {
        Object impl = bean.getIfAvailable();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("provider", provider);
        info.put("available", impl != null);
        info.put("impl", impl == null ? "无可用实现（检查 provider 配置）" : impl.getClass().getSimpleName());
        return info;
    }
}

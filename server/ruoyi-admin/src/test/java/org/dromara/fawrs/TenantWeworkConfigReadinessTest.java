package org.dromara.fawrs;

import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class TenantWeworkConfigReadinessTest {

    @Test
    void wxTransferReadinessRequiresCorpIdentityForOpenidConversion() {
        TenantWeworkConfig config = completeWxTransferConfig();
        config.setCorpId(null);
        config.setCorpSecretEnc(null);
        TenantWeworkConfigService service = new TenantWeworkConfigService(null, null, new IntegrationProperties());

        List<String> missing = service.missingRedpackFields(config);

        assertTrue(missing.contains("corpId"), missing.toString());
        assertTrue(missing.contains("corpSecret"), missing.toString());
        assertFalse(service.redpackReady(config));
    }

    private TenantWeworkConfig completeWxTransferConfig() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setProvider(TenantWeworkConfig.PROVIDER_WX_TRANSFER);
        config.setCorpId("ww-corp");
        config.setCorpSecretEnc("secret-enc");
        config.setMchId("1900000000");
        config.setTransferMode(TenantWeworkConfig.TRANSFER_MODE_CONFIRM);
        config.setTransferAppid("wx-app");
        config.setTransferSceneId("1000");
        config.setApiV3KeyEnc("v3-enc");
        config.setMerchantPrivateKeyEnc("private-key-enc");
        config.setMerchantCertSerial("serial");
        config.setWechatpayPublicKeyId("pub-key-id");
        config.setWechatpayPublicKeyEnc("pub-key-enc");
        return config;
    }
}

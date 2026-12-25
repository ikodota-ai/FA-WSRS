package org.dromara.fawrs;

import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("dev")
class TenantWeworkConfigReadinessTest {

    @Test
    void wxTransferIdentityCanBeSavedBeforePayoutMaterialsAreComplete() {
        TenantWeworkConfigMapper configMapper = mock(TenantWeworkConfigMapper.class);
        when(configMapper.selectOne(any())).thenReturn(null);
        TenantWeworkConfigService service = new TenantWeworkConfigService(
            configMapper, null, new IntegrationProperties());
        WeworkConfigBody body = new WeworkConfigBody(
            TenantWeworkConfig.PROVIDER_WX_TRANSFER, "ww-corp", "corp-secret", null,
            null, null, null, "身份联调草稿", "100001", "callback-token",
            "a".repeat(43), "staff-user", null, null, null, null);

        assertDoesNotThrow(() -> service.save("952446", body));

        ArgumentCaptor<TenantWeworkConfig> captor = ArgumentCaptor.forClass(TenantWeworkConfig.class);
        verify(configMapper).insert(captor.capture());
        TenantWeworkConfig saved = captor.getValue();
        assertTrue(service.msgReady(saved));
        assertTrue(service.contactReady(saved));
        assertFalse(service.redpackReady(saved));
        assertTrue(service.missingRedpackFields(saved).containsAll(List.of(
            "mchId", "transferAppid", "transferSceneId", "apiV3Key",
            "merchantPrivateKey", "merchantCertSerial", "wechatpayPublicKeyId",
            "wechatpayPublicKey")));
    }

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

    @Test
    void weworkIdentityDoesNotDependOnPayoutProvider() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setProvider(TenantWeworkConfig.PROVIDER_MOCK);
        config.setCorpId("ww-corp");
        config.setCorpSecretEnc("secret-enc");
        TenantWeworkConfigService service = new TenantWeworkConfigService(null, null, new IntegrationProperties());

        assertTrue(service.supportsWeworkIdentity(config));

        config.setCorpSecretEnc(null);
        assertFalse(service.supportsWeworkIdentity(config));
    }

    @Test
    void basicSectionSaveDoesNotOverwriteContactOrPayoutFields() {
        TenantWeworkConfig existing = completeWxTransferConfig();
        existing.setId(7L);
        existing.setTenantId("952446");
        existing.setContactUserids("staff-old");
        existing.setContactConfigId("contact-config-old");
        existing.setContactQrUrl("https://example.com/old-qr.png");
        TenantWeworkConfigMapper configMapper = mock(TenantWeworkConfigMapper.class);
        org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper paymentOrderMapper =
            mock(org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper.class);
        when(configMapper.selectOne(any())).thenReturn(existing);
        TenantWeworkConfigService service = new TenantWeworkConfigService(
            configMapper, paymentOrderMapper, new IntegrationProperties());
        WeworkConfigBody body = new WeworkConfigBody(
            null, "ww-new", null, null, null, null, null, null,
            "agent-new", null, null, null, null, null, null, null);

        service.save("952446", body, "basic");

        verify(configMapper).updateById(existing);
        assertEquals("ww-new", existing.getCorpId());
        assertEquals("agent-new", existing.getAgentId());
        assertEquals("staff-old", existing.getContactUserids());
        assertEquals("contact-config-old", existing.getContactConfigId());
        assertEquals("https://example.com/old-qr.png", existing.getContactQrUrl());
        assertEquals(TenantWeworkConfig.PROVIDER_WX_TRANSFER, existing.getProvider());
        assertEquals("1900000000", existing.getMchId());
        assertEquals("wx-app", existing.getTransferAppid());
        assertEquals("1000", existing.getTransferSceneId());
        verifyNoInteractions(paymentOrderMapper);
    }

    @Test
    void contactSectionSaveDoesNotOverwriteBasicOrPayoutFields() {
        TenantWeworkConfig existing = completeWxTransferConfig();
        existing.setId(8L);
        existing.setTenantId("952446");
        existing.setContactUserids("staff-old");
        existing.setContactConfigId("contact-config-old");
        existing.setContactQrUrl("https://example.com/old-qr.png");
        TenantWeworkConfigMapper configMapper = mock(TenantWeworkConfigMapper.class);
        org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper paymentOrderMapper =
            mock(org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper.class);
        when(configMapper.selectOne(any())).thenReturn(existing);
        TenantWeworkConfigService service = new TenantWeworkConfigService(
            configMapper, paymentOrderMapper, new IntegrationProperties());
        WeworkConfigBody body = new WeworkConfigBody(
            null, null, null, null, null, "contact-config-new", null, null,
            null, null, null, "staff-new", null, null, null, null);

        service.save("952446", body, "contact");

        verify(configMapper).updateById(existing);
        assertEquals("staff-new", existing.getContactUserids());
        assertEquals("contact-config-new", existing.getContactConfigId());
        assertEquals("https://example.com/old-qr.png", existing.getContactQrUrl());
        assertEquals("ww-corp", existing.getCorpId());
        assertEquals("agent-1", existing.getAgentId());
        assertEquals(TenantWeworkConfig.PROVIDER_WX_TRANSFER, existing.getProvider());
        assertEquals("1900000000", existing.getMchId());
        assertEquals("wx-app", existing.getTransferAppid());
        verifyNoInteractions(paymentOrderMapper);
    }

    @Test
    void payoutSectionSaveDoesNotOverwriteBasicOrContactFields() {
        TenantWeworkConfig existing = completeWxTransferConfig();
        existing.setId(9L);
        existing.setTenantId("952446");
        existing.setContactUserids("staff-old");
        existing.setContactConfigId("contact-config-old");
        TenantWeworkConfigMapper configMapper = mock(TenantWeworkConfigMapper.class);
        org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper paymentOrderMapper =
            mock(org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper.class);
        when(configMapper.selectOne(any())).thenReturn(existing);
        TenantWeworkConfigService service = new TenantWeworkConfigService(
            configMapper, paymentOrderMapper, new IntegrationProperties());
        WeworkConfigBody body = new WeworkConfigBody(
            TenantWeworkConfig.PROVIDER_WEWORK, null, null, "1900000001", null,
            null, null, null, null, null, null, null,
            "pay-agent-new", null, null, null,
            null, null, null, null, null, null, null, null, null);

        service.save("952446", body, "payout");

        verify(configMapper).updateById(existing);
        assertEquals(TenantWeworkConfig.PROVIDER_WEWORK, existing.getProvider());
        assertEquals("1900000001", existing.getMchId());
        assertEquals("pay-agent-new", existing.getPayAgentId());
        assertEquals("ww-corp", existing.getCorpId());
        assertEquals("agent-1", existing.getAgentId());
        assertEquals("staff-old", existing.getContactUserids());
        assertEquals("contact-config-old", existing.getContactConfigId());
    }

    private TenantWeworkConfig completeWxTransferConfig() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setProvider(TenantWeworkConfig.PROVIDER_WX_TRANSFER);
        config.setCorpId("ww-corp");
        config.setCorpSecretEnc("secret-enc");
        config.setAgentId("agent-1");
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

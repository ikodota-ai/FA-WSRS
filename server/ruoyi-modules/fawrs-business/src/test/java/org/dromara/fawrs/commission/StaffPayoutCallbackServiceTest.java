package org.dromara.fawrs.commission;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffPayoutEvent;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.mapper.StaffPayoutEventMapper;
import org.dromara.fawrs.commission.service.StaffPayoutCallbackService;
import org.dromara.fawrs.commission.service.StaffWxPayoutService;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WxTransferCallbackException;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Crypto;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Signer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class StaffPayoutCallbackServiceTest {

    private static final String API_V3_KEY = "0123456789abcdef0123456789abcdef";

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffPayoutEvent.class);
    }

    @Mock private TenantWeworkConfigService configService;
    @Mock private WxPayV3Signer signer;
    @Mock private StaffPayoutEventMapper eventMapper;
    @Mock private StaffWxPayoutService wxPayoutService;
    @InjectMocks private StaffPayoutCallbackService callbackService;

    private TenantWeworkConfig config;
    private StaffPayoutOrder order;

    @BeforeEach
    void setUp() {
        config = new TenantWeworkConfig();
        config.setProvider(TenantWeworkConfig.PROVIDER_WX_TRANSFER);
        config.setMchId("mch-1");
        config.setWechatpayPublicKeyId("pub-key-id");
        when(configService.getByTenant("100001")).thenReturn(config);
        when(configService.wechatpayPublicKeyOf(config)).thenReturn("public-key");
        when(configService.apiV3KeyOf(config)).thenReturn(API_V3_KEY);
        when(signer.verify(anyString(), anyString(), anyString(), anyString(), anyString()))
            .thenReturn(true);
        order = new StaffPayoutOrder();
        order.setId(88L);
        order.setTenantId("100001");
        order.setPayoutNo("SP-88");
        order.setChannel(StaffCommissionConfig.CHANNEL_WX_TRANSFER);
        order.setStatus(StaffPayoutOrder.STATUS_UNKNOWN);
        order.setAmountFen(1000);
        order.setAppid("wx-staff-app");
        order.setMchId("mch-1");
    }

    @Test
    void duplicateProcessedEventDoesNotQueryOrTransferAgain() {
        when(wxPayoutService.requireByPayoutNo("100001", "SP-88")).thenReturn(order);
        StaffPayoutEvent event = new StaffPayoutEvent();
        event.setId(5L);
        event.setEventId("evt-1");
        event.setPayoutNo("SP-88");
        event.setProcessStatus(StaffPayoutEvent.PROCESS_PROCESSED);
        when(eventMapper.selectOne(any())).thenReturn(event);

        handle(callbackBody("evt-1", 1000));

        verify(wxPayoutService, never()).syncByPayoutNo(anyString(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void callbackCannotTargetCustomerPaymentOrderOrUnknownBill() {
        when(wxPayoutService.requireByPayoutNo("100001", "SP-88"))
            .thenThrow(new ServiceException("付款单不存在", 404));

        assertThrows(WxTransferCallbackException.class, () -> handle(callbackBody("evt-2", 1000)));
        verify(eventMapper, never()).insert(any(StaffPayoutEvent.class));
        verify(wxPayoutService, never()).syncByPayoutNo(anyString(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void callbackAmountMismatchIsRejectedBeforeEventAndQuery() {
        when(wxPayoutService.requireByPayoutNo("100001", "SP-88")).thenReturn(order);

        assertThrows(WxTransferCallbackException.class, () -> handle(callbackBody("evt-3", 999)));
        verify(eventMapper, never()).insert(any(StaffPayoutEvent.class));
        verify(wxPayoutService, never()).syncByPayoutNo(anyString(), anyString(), any(LocalDateTime.class));
    }

    private void handle(String body) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        callbackService.handle("100001", timestamp, "nonce", "signature", "pub-key-id", body);
    }

    private String callbackBody(String eventId, int amount) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("out_bill_no", "SP-88");
        data.put("state", "SUCCESS");
        data.put("mch_id", "mch-1");
        data.put("appid", "wx-staff-app");
        data.put("transfer_amount", amount);
        String plaintext = JSONUtil.toJsonStr(data);
        String nonce = "callback-nonce";
        String associatedData = "transfer";
        String ciphertext = encrypt(plaintext, nonce, associatedData);

        Map<String, Object> resource = new LinkedHashMap<>();
        resource.put("algorithm", "AEAD_AES_256_GCM");
        resource.put("associated_data", associatedData);
        resource.put("nonce", nonce);
        resource.put("ciphertext", ciphertext);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("id", eventId);
        envelope.put("event_type", "MCHTRANSFER.BILL.FINISHED");
        envelope.put("resource", resource);
        return JSONUtil.toJsonStr(envelope);
    }

    private String encrypt(String plaintext, String nonce, String associatedData) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(API_V3_KEY.getBytes(StandardCharsets.UTF_8), "AES"),
                new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8)));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

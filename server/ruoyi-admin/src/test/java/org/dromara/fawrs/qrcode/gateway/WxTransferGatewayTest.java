package org.dromara.fawrs.qrcode.gateway;

import cn.hutool.json.JSONUtil;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Client;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Exception;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class WxTransferGatewayTest {

    private static final String TENANT = "100001";
    private static final String SEND_PATH = "/v3/fund-app/mch-transfer/transfer-bills";

    private TenantWeworkConfigService configService;
    private WxPayV3Client client;
    private WxTransferGateway gateway;

    @BeforeEach
    void setUp() {
        configService = mock(TenantWeworkConfigService.class);
        client = mock(WxPayV3Client.class);
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setTenantId(TENANT);
        config.setMchId("1900000000");
        config.setTransferAppid("wx-transfer-app");
        config.setTransferSceneId("SCENE-001");
        config.setTransferSceneReport("[{\"info_type\":\"活动名称\",\"info_content\":\"扫码领奖\"}]");
        when(configService.getByTenant(TENANT)).thenReturn(config);
        when(configService.apiV3KeyOf(config)).thenReturn("0123456789abcdef0123456789abcdef");
        when(configService.merchantPrivateKeyOf(config)).thenReturn("private-key");
        when(configService.wechatpayPublicKeyOf(config)).thenReturn("public-key");

        IntegrationProperties properties = new IntegrationProperties();
        properties.getQrcode().setClaimBaseUrl("https://example.com/fawrs/qrcode/r");
        gateway = new WxTransferGateway(configService, client, properties);
    }

    @Test
    void waitUserConfirmReturnsPendingPackageAndRequestHasNoUserName() {
        when(client.post(any(), eq(SEND_PATH), any())).thenReturn(JSONUtil.parseObj(
            "{\"out_bill_no\":\"BILL001\",\"transfer_bill_no\":\"WX001\","
                + "\"state\":\"WAIT_USER_CONFIRM\",\"package_info\":\"package-value\"}"));

        RedpackResult result = gateway.send(command());

        assertEquals(RedpackStatus.PENDING, result.status());
        assertEquals("WAIT_USER_CONFIRM", result.channelStatus());
        assertEquals("package-value", result.packageInfo());
        assertEquals("WX001", result.channelOrderNo());

        ArgumentCaptor<Object> bodyCaptor = ArgumentCaptor.forClass(Object.class);
        verify(client).post(any(), eq(SEND_PATH), bodyCaptor.capture());
        var request = JSONUtil.parseObj(JSONUtil.toJsonStr(bodyCaptor.getValue()));
        assertEquals("wx-transfer-app", request.getStr("appid"));
        assertEquals("BILL001", request.getStr("out_bill_no"));
        assertEquals(100, request.getInt("transfer_amount"));
        assertEquals("SCENE-001", request.getStr("transfer_scene_id"));
        assertFalse(request.containsKey("user_name"));
        assertTrue(request.getStr("notify_url").endsWith(
            "/fawrs/qrcode/wx-transfer/callback/100001"));
    }

    @ParameterizedTest
    @CsvSource({
        "ACCEPTED,PENDING", "PROCESSING,PENDING", "TRANSFERING,PENDING",
        "CANCELING,PENDING", "SUCCESS,SUCCESS", "FAIL,FAILED", "CANCELLED,FAILED"
    })
    void mapsChannelStates(String state, RedpackStatus expected) {
        when(client.post(any(), anyString(), any())).thenReturn(JSONUtil.parseObj(
            "{\"out_bill_no\":\"BILL001\",\"state\":\"" + state + "\"}"));

        RedpackResult result = gateway.send(command());

        assertEquals(expected, result.status());
        assertEquals(state, result.channelStatus());
    }

    @Test
    void timeoutIsUnknownAndKeepsOriginalBillNo() {
        when(client.post(any(), anyString(), any())).thenThrow(
            new WxPayV3Exception("timeout", 0, "TRANSPORT_ERROR", true));
        RedpackCommand command = command();

        RedpackResult result = gateway.send(command);

        assertEquals(RedpackStatus.UNKNOWN, result.status());
        assertEquals("BILL001", command.mchBillNo());
    }

    @Test
    void queryAlwaysUsesOutBillNo() {
        when(client.get(any(), eq("/v3/fund-app/mch-transfer/transfer-bills/out-bill-no/BILL001")))
            .thenReturn(JSONUtil.parseObj("{\"state\":\"SUCCESS\",\"transfer_bill_no\":\"WX001\"}"));

        RedpackResult result = gateway.query(command());

        assertEquals(RedpackStatus.SUCCESS, result.status());
        assertEquals("WX001", result.channelOrderNo());
    }

    @Test
    void firstAutoTransferUsesPreAuthorizationEndpoint() {
        when(client.post(any(), eq(WxTransferGateway.PRE_AUTH_PATH), any())).thenReturn(
            JSONUtil.parseObj("{\"state\":\"WAIT_USER_CONFIRM\",\"package_info\":\"package\"}"));
        RedpackCommand command = new RedpackCommand(TENANT, "wm-external", "openid-001",
            "BILL001", 100, "扫码领奖", QrcodeClaimLog.CHANNEL_WX_TRANSFER,
            TenantWeworkConfig.TRANSFER_MODE_AUTO, "wx-transfer-app", "AUTH001", false);

        gateway.send(command);

        ArgumentCaptor<Object> bodyCaptor = ArgumentCaptor.forClass(Object.class);
        verify(client).post(any(), eq(WxTransferGateway.PRE_AUTH_PATH), bodyCaptor.capture());
        var request = JSONUtil.parseObj(JSONUtil.toJsonStr(bodyCaptor.getValue()));
        assertEquals("AUTH001", request.getStr("out_authorization_no"));
    }

    @Test
    void authorizedTransferUsesAuthorizationEndpointWithoutChangingChannel() {
        when(client.post(any(), eq(WxTransferGateway.AUTH_TRANSFER_PATH), any())).thenReturn(
            JSONUtil.parseObj("{\"state\":\"ACCEPTED\"}"));
        RedpackCommand command = new RedpackCommand(TENANT, "wm-external", "openid-001",
            "BILL001", 100, "扫码领奖", QrcodeClaimLog.CHANNEL_WX_TRANSFER,
            TenantWeworkConfig.TRANSFER_MODE_AUTO, "wx-transfer-app", "AUTH001", true);

        RedpackResult result = gateway.send(command);

        assertEquals(RedpackStatus.PENDING, result.status());
        verify(client).post(any(), eq(WxTransferGateway.AUTH_TRANSFER_PATH), any());
    }

    private RedpackCommand command() {
        return new RedpackCommand(TENANT, "wm-external", "openid-001", "BILL001", 100,
            "扫码领奖", QrcodeClaimLog.CHANNEL_WX_TRANSFER,
            TenantWeworkConfig.TRANSFER_MODE_CONFIRM, "wx-transfer-app", null);
    }
}

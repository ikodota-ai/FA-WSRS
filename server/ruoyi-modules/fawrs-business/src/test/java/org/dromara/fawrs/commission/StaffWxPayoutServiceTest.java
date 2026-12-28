package org.dromara.fawrs.commission;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.domain.StaffReceiveBinding;
import org.dromara.fawrs.commission.dto.CommissionPayoutBody;
import org.dromara.fawrs.commission.service.CommissionPayoutService;
import org.dromara.fawrs.commission.service.StaffCommissionConfigService;
import org.dromara.fawrs.commission.service.StaffPayoutStateService;
import org.dromara.fawrs.commission.service.StaffReceiveBindingService;
import org.dromara.fawrs.commission.service.StaffWxPayoutService;
import org.dromara.fawrs.commission.service.StaffWxTransferGateway;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class StaffWxPayoutServiceTest {

    @Mock private CommissionPayoutService payoutService;
    @Mock private StaffPayoutStateService stateService;
    @Mock private StaffCommissionConfigService configService;
    @Mock private StaffReceiveBindingService bindingService;
    @Mock private TenantWeworkConfigService weworkConfigService;
    @Mock private StaffWxTransferGateway gateway;

    private StaffWxPayoutService wxPayoutService;
    private LocalDateTime now;
    private CommissionPayoutBody body;

    @BeforeEach
    void setUp() {
        wxPayoutService = new StaffWxPayoutService(payoutService, stateService, configService,
            bindingService, weworkConfigService, gateway);
        now = LocalDateTime.of(2026, 12, 28, 17, 0);
        body = new CommissionPayoutBody(55L, List.of(1L, 2L), StaffCommissionConfig.CHANNEL_WX_TRANSFER,
            "REQ-WX-1", null, null, "佣金", null);
    }

    @Test
    void missingIndependentSceneBlocksBeforePayoutAndRequest() {
        when(payoutService.findRequest("100001", "REQ-WX-1")).thenReturn(null);
        StaffCommissionConfig config = wxConfig();
        config.setWxSceneId(null);
        when(configService.get("100001")).thenReturn(config);
        when(configService.selectedChannels(config.getChannels())).thenCallRealMethod();

        assertThrows(ServiceException.class, () -> create());
        verifyNoInteractions(gateway, bindingService);
        verify(payoutService, never()).prepareWx(anyString(), any(), any(), anyString(),
            anyString(), anyLong(), anyString(), any());
    }

    @Test
    void missingStaffBindingBlocksBeforePayoutAndRequest() {
        prepareValidConfig();
        when(bindingService.requireBinding("100001", 55L, "wx-staff-app"))
            .thenThrow(new ServiceException("尚未绑定"));

        assertThrows(ServiceException.class, () -> create());
        verifyNoInteractions(gateway);
        verify(payoutService, never()).prepareWx(anyString(), any(), any(), anyString(),
            anyString(), anyLong(), anyString(), any());
    }

    @Test
    void existingInflightRequestReturnsOriginalOrderWithoutResend() {
        StaffPayoutOrder existing = order(88L, StaffPayoutOrder.STATUS_PROCESSING);
        when(payoutService.findRequest("100001", "REQ-WX-1")).thenReturn(existing);

        StaffPayoutOrder result = create();

        assertEquals(88L, result.getId());
        verifyNoInteractions(gateway, configService, bindingService, stateService);
        verify(payoutService, never()).prepareWx(anyString(), any(), any(), anyString(),
            anyString(), anyLong(), anyString(), any());
    }

    @Test
    void createCommitsOrderThenSendsOnceAndAppliesResult() {
        prepareValidConfig();
        StaffReceiveBinding binding = new StaffReceiveBinding();
        binding.setId(77L);
        when(bindingService.requireBinding("100001", 55L, "wx-staff-app")).thenReturn(binding);
        when(bindingService.requireOpenid("100001", 55L, "wx-staff-app")).thenReturn("openid-1");
        StaffPayoutOrder prepared = order(88L, StaffPayoutOrder.STATUS_PROCESSING);
        when(payoutService.prepareWx(eq("100001"), eq(body), eq(binding), eq("wx-staff-app"),
            eq("mch-1"), eq(9L), eq("财务"), eq(now))).thenReturn(prepared);
        StaffWxTransferGateway.Result pending = new StaffWxTransferGateway.Result(
            StaffWxTransferGateway.State.PENDING, "WX-BILL-1", "ACCEPTED",
            null, null, 1000, "wx-staff-app", "mch-1");
        when(gateway.send(prepared, "openid-1", "staff-scene")).thenReturn(pending);
        when(stateService.apply(88L, pending, false, now)).thenReturn(prepared);

        StaffPayoutOrder result = create();

        assertEquals(88L, result.getId());
        verify(gateway).send(prepared, "openid-1", "staff-scene");
        verify(stateService).apply(88L, pending, false, now);
    }

    @Test
    void syncQueriesSamePayoutNumberAndNeverResends() {
        StaffPayoutOrder order = order(88L, StaffPayoutOrder.STATUS_UNKNOWN);
        order.setPayoutNo("SP-88");
        when(payoutService.requireOrder("100001", 88L)).thenReturn(order);
        StaffWxTransferGateway.Result pending = new StaffWxTransferGateway.Result(
            StaffWxTransferGateway.State.PENDING, "WX-BILL-1", "PROCESSING",
            null, null, null, null, null);
        when(gateway.query(order)).thenReturn(pending);
        when(stateService.apply(88L, pending, true, now)).thenReturn(order);

        StaffPayoutOrder result = wxPayoutService.sync("100001", 88L, now);

        assertEquals(88L, result.getId());
        verify(gateway).query(order);
        verify(gateway, never()).send(any(), anyString(), anyString());
        verify(stateService).apply(88L, pending, true, now);
    }

    private StaffPayoutOrder create() {
        return wxPayoutService.create("100001", body, 9L, "财务", now);
    }

    private void prepareValidConfig() {
        when(payoutService.findRequest("100001", "REQ-WX-1")).thenReturn(null);
        StaffCommissionConfig config = wxConfig();
        when(configService.get("100001")).thenReturn(config);
        when(configService.selectedChannels(config.getChannels())).thenCallRealMethod();
        when(weworkConfigService.getByTenant("100001")).thenReturn(tenantConfig());
    }

    private StaffCommissionConfig wxConfig() {
        StaffCommissionConfig config = StaffCommissionConfig.defaults("100001");
        config.setChannels(StaffCommissionConfig.CHANNEL_WX_TRANSFER);
        config.setWxSceneId("staff-scene");
        return config;
    }

    private TenantWeworkConfig tenantConfig() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setProvider(TenantWeworkConfig.PROVIDER_WX_TRANSFER);
        config.setTransferAppid("wx-staff-app");
        config.setMchId("mch-1");
        config.setApiV3KeyEnc("api-v3-enc");
        config.setMerchantPrivateKeyEnc("private-key-enc");
        config.setMerchantCertSerial("serial");
        config.setWechatpayPublicKeyId("pub-key-id");
        config.setWechatpayPublicKeyEnc("pub-key-enc");
        return config;
    }

    private StaffPayoutOrder order(Long id, String status) {
        StaffPayoutOrder order = new StaffPayoutOrder();
        order.setId(id);
        order.setTenantId("100001");
        order.setPayoutNo("SP-" + id);
        order.setStatus(status);
        order.setAmountFen(1000);
        order.setAppid("wx-staff-app");
        order.setMchId("mch-1");
        return order;
    }
}

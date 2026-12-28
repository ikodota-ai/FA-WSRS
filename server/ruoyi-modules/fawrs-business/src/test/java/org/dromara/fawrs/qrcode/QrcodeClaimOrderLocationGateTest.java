package org.dromara.fawrs.qrcode;

import cn.hutool.crypto.digest.DigestUtil;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.service.QrcodeClaimConfigService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimOrderService;
import org.dromara.fawrs.qrcode.service.QrcodeCycleService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerService;
import org.dromara.fawrs.qrcode.service.QrcodeLocationService;
import org.dromara.fawrs.qrcode.service.QrcodeRewardDrawService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeClaimOrderLocationGateTest {

    @Mock private QrcodePaymentOrderMapper orderMapper;
    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeWeworkBindMapper bindMapper;
    @Mock private QrcodeCustomerService customerService;
    @Mock private QrcodeActivityMapper activityMapper;
    @Mock private QrcodeClaimLogMapper claimLogMapper;
    @Mock private TenantWeworkConfigService configService;
    @Mock private SaleOrderQrcodeMapper orderQrcodeMapper;
    @Mock private SaleOrderMapper saleOrderMapper;
    @Mock private QrcodeRewardDrawService rewardDrawService;
    @Mock private QrcodeClaimConfigService claimConfigService;
    @Mock private QrcodeCycleService cycleService;
    @Mock private QrcodeRiskGuard riskGuard;
    @Mock private QrcodeLocationService locationService;
    @InjectMocks private QrcodeClaimOrderService orderService;

    private QrcodeClaimTicket ticket;
    private QrcodeUniqueCode code;
    private QrcodeWeworkBind bind;
    private QrcodeCodeCycle cycle;
    private QrcodeActivity activity;

    @BeforeEach
    void setUp() {
        ticket = new QrcodeClaimTicket("token", 601L, 901L, LocalDateTime.now().plusHours(1));
        code = new QrcodeUniqueCode();
        code.setId(901L);
        code.setTenantId("100001");
        code.setActivityId(801L);
        code.setCurrentCycleId(701L);
        code.setStatus(QrcodeUniqueCode.STATUS_REPORTED);
        bind = new QrcodeWeworkBind();
        bind.setId(601L);
        bind.setCodeId(901L);
        bind.setTenantId("100001");
        bind.setCustomerId(501L);
        bind.setExternalUserid("external-1");
        cycle = new QrcodeCodeCycle();
        cycle.setId(701L);
        cycle.setStatus(QrcodeCodeCycle.STATUS_REPORTED);
        activity = new QrcodeActivity();
        activity.setId(801L);
        activity.setStatus(QrcodeActivity.STATUS_ENABLED);
        activity.setClaimEnabled("1");

        when(codeMapper.selectById(901L)).thenReturn(code);
        when(bindMapper.selectById(601L)).thenReturn(bind);
        when(cycleService.requireCurrent(code)).thenReturn(cycle);
        lenient().when(activityMapper.selectById(801L)).thenReturn(activity);
    }

    @Test
    void locationGateRunsBeforePrizeAndBudgetOccupation() {
        doThrow(new ServiceException("需要定位")).when(locationService).assertClaimAllowed(
            eq(activity), eq(code), eq(cycle), eq(601L), any(LocalDateTime.class));

        ServiceException error = assertThrows(ServiceException.class, () -> orderService.createOrder(ticket));

        assertEquals("需要定位", error.getMessage());
        verify(locationService).assertClaimAllowed(eq(activity), eq(code), eq(cycle), eq(601L),
            any(LocalDateTime.class));
        verify(rewardDrawService, never()).drawAndOccupy(any());
    }

    @Test
    void existingInflightOrderReturnsBeforeLocationGate() {
        code.setClaimInflightNo("PAY-1");
        QrcodePaymentOrder existing = new QrcodePaymentOrder();
        existing.setId(1L);
        existing.setUserHash(DigestUtil.sha256Hex("external-1"));
        when(orderMapper.selectOne(any())).thenReturn(existing);

        QrcodePaymentOrder result = orderService.createOrder(ticket);

        assertSame(existing, result);
        verify(locationService, never()).assertClaimAllowed(any(), any(), any(), any(), any());
        verify(rewardDrawService, never()).drawAndOccupy(any());
    }
}

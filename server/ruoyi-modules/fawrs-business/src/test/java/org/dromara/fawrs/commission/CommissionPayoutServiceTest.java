package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffPayoutAudit;
import org.dromara.fawrs.commission.domain.StaffPayoutItem;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.dto.CommissionPayoutBody;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutAuditMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutItemMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.commission.service.CommissionPayoutService;
import org.dromara.fawrs.commission.service.CommissionSettlementService;
import org.dromara.fawrs.commission.service.StaffCommissionConfigService;
import org.dromara.fawrs.notify.event.CommissionPayoutResultEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class CommissionPayoutServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecord.class);
        TableInfoHelper.initTableInfo(assistant, StaffPayoutOrder.class);
    }

    @Mock private StaffPayoutOrderMapper orderMapper;
    @Mock private StaffPayoutItemMapper itemMapper;
    @Mock private StaffCommissionRecordMapper recordMapper;
    @Mock private StaffPayoutAuditMapper auditMapper;
    @Mock private StaffCommissionConfigService configService;
    @Mock private CommissionSettlementService settlementService;
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private CommissionPayoutService payoutService;

    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.of(2026, 12, 28, 15, 0);
    }

    @Test
    void offlinePaymentCreatesOneSuccessfulOrderAndMarksCommissionsPaid() {
        StaffCommissionRecord first = available(1L, 600);
        StaffCommissionRecord second = available(2L, 400);
        when(orderMapper.selectOne(any())).thenReturn(null);
        when(recordMapper.selectList(any())).thenReturn(List.of(first, second));
        when(settlementService.balance("100001", 55L)).thenReturn(balance(1000));
        StaffCommissionConfig config = StaffCommissionConfig.defaults("100001");
        when(configService.get("100001")).thenReturn(config);
        when(configService.selectedChannels(config.getChannels())).thenCallRealMethod();

        StaffPayoutOrder order = payoutService.createOffline("100001", body(
            List.of(1L, 2L), "OFFLINE_WECHAT", "REQ-1"), 9L, "财务", now);

        assertEquals(1000, order.getAmountFen());
        assertEquals(StaffPayoutOrder.STATUS_SUCCESS, order.getStatus());
        assertEquals("WX-TX-1", order.getTransactionNo());
        assertEquals(StaffCommissionRecord.STATUS_PAID, first.getStatus());
        assertEquals(StaffCommissionRecord.STATUS_PAID, second.getStatus());
        verify(itemMapper, org.mockito.Mockito.times(2)).insert(any(StaffPayoutItem.class));
        verify(auditMapper).insert(any(StaffPayoutAudit.class));
        verify(eventPublisher).publishEvent(any(CommissionPayoutResultEvent.class));
    }

    @Test
    void duplicateRequestReturnsOriginalOrderWithoutAnotherPayment() {
        StaffPayoutOrder existing = new StaffPayoutOrder();
        existing.setId(88L);
        existing.setRequestNo("REQ-1");
        when(orderMapper.selectOne(any())).thenReturn(existing);

        StaffPayoutOrder result = payoutService.createOffline("100001", body(
            List.of(1L), "OFFLINE_WECHAT", "REQ-1"), 9L, "财务", now);

        assertEquals(88L, result.getId());
        verify(orderMapper, never()).insert(any(StaffPayoutOrder.class));
        verify(recordMapper, never()).selectList(any());
    }

    @Test
    void missingSelectedCommissionIsRejected() {
        when(orderMapper.selectOne(any())).thenReturn(null);
        enabledWechatChannel();
        when(recordMapper.selectList(any())).thenReturn(List.of(available(1L, 600)));

        assertThrows(ServiceException.class, () -> payoutService.createOffline("100001", body(
            List.of(1L, 2L), "OFFLINE_WECHAT", "REQ-2"), 9L, "财务", now));
        verify(orderMapper, never()).insert(any(StaffPayoutOrder.class));
    }

    @Test
    void payoutCannotExceedWithdrawableBalanceAfterRecovery() {
        StaffCommissionRecord row = available(1L, 1000);
        when(orderMapper.selectOne(any())).thenReturn(null);
        enabledWechatChannel();
        when(recordMapper.selectList(any())).thenReturn(List.of(row));
        when(settlementService.balance("100001", 55L)).thenReturn(balance(600));

        assertThrows(ServiceException.class, () -> payoutService.createOffline("100001", body(
            List.of(1L), "OFFLINE_WECHAT", "REQ-3"), 9L, "财务", now));
        verify(orderMapper, never()).insert(any(StaffPayoutOrder.class));
    }

    @Test
    void disabledChannelIsRejectedBeforeCreatingOrder() {
        when(orderMapper.selectOne(any())).thenReturn(null);
        StaffCommissionConfig config = StaffCommissionConfig.defaults("100001");
        config.setChannels("OFFLINE_BANK");
        when(configService.get("100001")).thenReturn(config);
        when(configService.selectedChannels(config.getChannels())).thenCallRealMethod();

        assertThrows(ServiceException.class, () -> payoutService.createOffline("100001", body(
            List.of(1L), "OFFLINE_WECHAT", "REQ-4"), 9L, "财务", now));
        verify(recordMapper, never()).selectList(any());
    }

    private CommissionPayoutBody body(List<Long> ids, String channel, String requestNo) {
        return new CommissionPayoutBody(55L, ids, channel, requestNo,
            "WX-TX-1", "https://oss/voucher.jpg", "线下已转账", null);
    }

    private void enabledWechatChannel() {
        StaffCommissionConfig config = StaffCommissionConfig.defaults("100001");
        when(configService.get("100001")).thenReturn(config);
        when(configService.selectedChannels(config.getChannels())).thenCallRealMethod();
    }

    private StaffCommissionRecord available(Long id, int amount) {
        StaffCommissionRecord row = new StaffCommissionRecord();
        row.setId(id);
        row.setTenantId("100001");
        row.setSalespersonId(55L);
        row.setSalespersonName("王小花");
        row.setAmountFen(amount);
        row.setDeductedFen(0);
        row.setStatus(StaffCommissionRecord.STATUS_AVAILABLE);
        return row;
    }

    private StaffCommissionBalance balance(int withdrawable) {
        return new StaffCommissionBalance(0, 1000, 0, 0, 0, 0, withdrawable);
    }
}

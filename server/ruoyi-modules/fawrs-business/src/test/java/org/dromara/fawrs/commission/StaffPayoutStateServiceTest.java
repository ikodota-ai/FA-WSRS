package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffPayoutItem;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutAuditMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutItemMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.commission.service.StaffPayoutStateService;
import org.dromara.fawrs.commission.service.StaffWxTransferGateway;
import org.dromara.fawrs.notify.event.CommissionPayoutResultEvent;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class StaffPayoutStateServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffPayoutOrder.class);
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecord.class);
    }

    @Mock private StaffPayoutOrderMapper orderMapper;
    @Mock private StaffPayoutItemMapper itemMapper;
    @Mock private StaffCommissionRecordMapper recordMapper;
    @Mock private StaffPayoutAuditMapper auditMapper;
    @Mock private QrcodeRiskGuard riskGuard;
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private StaffPayoutStateService stateService;

    private LocalDateTime now;
    private StaffPayoutOrder order;
    private StaffPayoutItem item;
    private StaffCommissionRecord record;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.of(2026, 12, 28, 18, 0);
        order = new StaffPayoutOrder();
        order.setId(88L);
        order.setTenantId("100001");
        order.setPayoutNo("SP-88");
        order.setStatus(StaffPayoutOrder.STATUS_PROCESSING);
        order.setAmountFen(1000);
        order.setAppid("wx-staff-app");
        order.setMchId("mch-1");
        item = new StaffPayoutItem();
        item.setPayoutId(88L);
        item.setCommissionId(1L);
        item.setAmountFen(1000);
        record = new StaffCommissionRecord();
        record.setId(1L);
        record.setTenantId("100001");
        record.setSalespersonId(55L);
        record.setStoreId(66L);
        record.setAmountFen(1000);
        record.setDeductedFen(0);
        record.setStatus(StaffCommissionRecord.STATUS_PAYING);
        when(orderMapper.selectOne(any())).thenReturn(order);
    }

    @Test
    void successValidatesIdentityAndMarksCommissionsPaid() {
        when(itemMapper.selectList(any())).thenReturn(List.of(item));
        when(recordMapper.selectList(any())).thenReturn(List.of(record));
        StaffWxTransferGateway.Result result = success(1000, "wx-staff-app", "mch-1");

        stateService.apply(88L, result, true, now);

        assertEquals(StaffPayoutOrder.STATUS_SUCCESS, order.getStatus());
        assertEquals("WX-BILL-1", order.getChannelOrderNo());
        assertEquals(StaffCommissionRecord.STATUS_PAID, record.getStatus());
        assertEquals(88L, record.getPayoutOrderId());
        assertEquals(now, record.getPaidTime());
        verify(recordMapper).updateById(record);
        verify(eventPublisher).publishEvent(any(CommissionPayoutResultEvent.class));
    }

    @Test
    void successWithMismatchedAmountDoesNotFinishOrder() {
        StaffWxTransferGateway.Result result = success(999, "wx-staff-app", "mch-1");

        assertThrows(ServiceException.class, () -> stateService.apply(88L, result, true, now));
        assertEquals(StaffPayoutOrder.STATUS_PROCESSING, order.getStatus());
        verify(recordMapper, never()).updateById(any(StaffCommissionRecord.class));
    }

    @Test
    void definiteFailureRestoresAvailableOrFrozenCommission() {
        when(itemMapper.selectList(any())).thenReturn(List.of(item));
        when(recordMapper.selectList(any())).thenReturn(List.of(record));
        when(riskGuard.isCommissionFrozen("100001", 55L, 66L)).thenReturn(true);
        StaffWxTransferGateway.Result result = new StaffWxTransferGateway.Result(
            StaffWxTransferGateway.State.FAILED, null, "FAIL", "NAME_MISMATCH",
            "姓名不一致", null, null, null);

        stateService.apply(88L, result, true, now);

        assertEquals(StaffPayoutOrder.STATUS_FAILED, order.getStatus());
        assertEquals("NAME_MISMATCH", order.getFailCode());
        assertEquals(StaffCommissionRecord.STATUS_FROZEN, record.getStatus());
        verify(recordMapper).updateById(record);
    }

    @Test
    void unknownResultKeepsPayingAndSchedulesAnotherQuery() {
        StaffWxTransferGateway.Result result = new StaffWxTransferGateway.Result(
            StaffWxTransferGateway.State.UNKNOWN, null, null, "SYSTEM_ERROR",
            "系统繁忙", null, null, null);

        stateService.apply(88L, result, true, now);

        assertEquals(StaffPayoutOrder.STATUS_UNKNOWN, order.getStatus());
        assertEquals(1, order.getQueryCount());
        verify(itemMapper, never()).selectList(any());
        verify(recordMapper, never()).updateById(any(StaffCommissionRecord.class));
    }

    @Test
    void duplicateTerminalCallbackDoesNotMutateAgain() {
        order.setStatus(StaffPayoutOrder.STATUS_SUCCESS);
        StaffWxTransferGateway.Result result = success(1000, "wx-staff-app", "mch-1");

        stateService.apply(88L, result, true, now);

        verify(itemMapper, never()).selectList(any());
        verify(recordMapper, never()).updateById(any(StaffCommissionRecord.class));
    }

    private StaffWxTransferGateway.Result success(int amount, String appid, String mchId) {
        return new StaffWxTransferGateway.Result(StaffWxTransferGateway.State.SUCCESS,
            "WX-BILL-1", "SUCCESS", null, null, amount, appid, mchId);
    }
}

package org.dromara.fawrs.notify.event;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.notify.service.NotifyPersonalService;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnCode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnCodeMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class OrderNotificationListenerTest {

    @Mock private NotifyPersonalService personalService;
    @Mock private StaffCommissionRecordMapper commissionRecordMapper;
    @Mock private SaleReturnCodeMapper returnCodeMapper;
    @Mock private QrcodeCodeCycleMapper cycleMapper;
    @Mock private SaleOrderMapper orderMapper;

    private OrderNotificationListener listener;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecord.class);
        TableInfoHelper.initTableInfo(assistant, SaleReturnCode.class);
        TableInfoHelper.initTableInfo(assistant, SaleOrder.class);
        listener = new OrderNotificationListener(personalService, commissionRecordMapper,
            returnCodeMapper, cycleMapper, orderMapper);
    }

    @Test
    void saleNotificationIsOneMessageWithOrderCommissionTotal() {
        StaffCommissionRecord first = commission(55L, "店员甲", 120);
        StaffCommissionRecord second = commission(55L, "店员甲", 80);
        when(commissionRecordMapper.selectList(org.mockito.ArgumentMatchers.any()))
            .thenReturn(List.of(first, second));

        listener.onSaleReported(new SaleReportedEvent(
            "100001", 77L, "SO77", 55L, "店员甲", 2));

        verify(personalService).notifySalesperson(eq("100001"), eq(55L), eq("店员甲"),
            eq("sale_reported"), eq("销售上报成功"), contains("2.00"), eq("77"),
            eq("/pages/sale/detail?id=77"));
    }

    @Test
    void warehouseOrUnownedSaleDoesNotNotifyAnySalesperson() {
        listener.onSaleReported(new SaleReportedEvent(
            "100001", 78L, "SO78", null, null, 1));

        verifyNoInteractions(personalService, commissionRecordMapper);
    }

    @Test
    void returnNotificationUsesCommissionOwnerAndReturnIdForIdempotency() {
        StaffCommissionRecord record = commission(55L, "店员甲", 199);
        record.setReturnId(91L);
        when(commissionRecordMapper.selectList(org.mockito.ArgumentMatchers.any()))
            .thenReturn(List.of(record));

        listener.onSaleReturned(new SaleReturnedEvent(
            "100001", 91L, "SR91", 77L, "SO77", 1));

        verify(personalService).notifySalesperson(eq("100001"), eq(55L), eq("店员甲"),
            eq("sale_returned"), eq("退货已受理"), contains("SR91"), eq("91"),
            eq("/pages/commission/index"));
        verify(returnCodeMapper, never()).selectList(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void payoutResultUsesPayoutOrderAsIdempotencyKey() {
        listener.onPayoutResult(new CommissionPayoutResultEvent(
            "100001", 88L, "SP-88", 55L, "店员甲", "SUCCESS", 1000, null));

        verify(personalService).notifySalesperson(eq("100001"), eq(55L), eq("店员甲"),
            eq("commission_payout_result"), eq("佣金已付款"), contains("10.00"), eq("88"),
            eq("/pages/commission/index"));
    }

    @Test
    void warehouseExceptionNotifiesCurrentEmployeeWithShipmentAsKey() {
        listener.onWarehouseShipException(new WarehouseShipExceptionEvent(
            "100001", 12L, "SH12", 34L, "MALL34", 901L, "仓管甲", 2));

        verify(personalService).notifyEmployee(eq("100001"), eq(901L), eq("仓管甲"),
            eq("warehouse_exception"), eq("发货异常待处理"), contains("2"), eq("12"),
            eq("/pages/warehouse/mall-orders"));
    }

    private StaffCommissionRecord commission(Long staffId, String name, int amountFen) {
        StaffCommissionRecord row = new StaffCommissionRecord();
        row.setTenantId("100001");
        row.setOrderId(77L);
        row.setSalespersonId(staffId);
        row.setSalespersonName(name);
        row.setAmountFen(amountFen);
        row.setExpectedSettleTime(LocalDateTime.now().plusDays(7));
        return row;
    }
}

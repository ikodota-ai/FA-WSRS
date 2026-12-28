package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.mapper.StaffCommissionDeductionMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecoveryMapper;
import org.dromara.fawrs.commission.service.StaffCommissionConfigService;
import org.dromara.fawrs.commission.service.StaffCommissionService;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class StaffCommissionServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecord.class);
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecovery.class);
    }

    @Mock private StaffCommissionConfigService configService;
    @Mock private StaffCommissionRecordMapper recordMapper;
    @Mock private StaffCommissionRecoveryMapper recoveryMapper;
    @Mock private StaffCommissionDeductionMapper deductionMapper;
    @Mock private SalespersonMapper salespersonMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private MerchantMapper merchantMapper;
    @Mock private QrcodeRiskGuard riskGuard;

    @InjectMocks private StaffCommissionService commissionService;

    private LocalDateTime now;
    private SaleOrder order;
    private SaleOrderItem item;
    private QrcodeCodeCycle cycle;
    private QrcodeUniqueCode code;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.of(2026, 12, 28, 10, 0);
        order = new SaleOrder();
        order.setId(701L);
        order.setTenantId("100001");
        order.setOrderNo("XS20261228001");
        order.setMerchantId(71L);
        order.setStoreId(72L);
        item = new SaleOrderItem();
        item.setId(901L);
        item.setProductCode("271012000002");
        item.setProductName("鞋垫");
        item.setColorName("均色");
        item.setSizeName("27");
        item.setBarcode("BTXXD0100027");
        item.setUnitPrice(new BigDecimal("199.00"));
        cycle = new QrcodeCodeCycle();
        cycle.setId(301L);
        cycle.setReportSalespersonId(55L);
        cycle.setReportStoreId(72L);
        cycle.setReportMerchantId(71L);
        code = new QrcodeUniqueCode();
        code.setId(88L);
        code.setUniqueValue("BTXXD010002701");
    }

    @Test
    void disabledConfigDoesNotCreateCommission() {
        when(configService.get("100001")).thenReturn(config("0"));

        commissionService.onReported(code, order, item, cycle, now);

        verify(recordMapper, never()).insert(any(StaffCommissionRecord.class));
    }

    @Test
    void reportCreatesIdempotentSnapshotWithFivePercentAndSevenDayTerm() {
        when(configService.get("100001")).thenReturn(config("1"));
        when(recordMapper.selectOne(any())).thenReturn(null);
        when(riskGuard.isCommissionFrozen("100001", 55L, 72L)).thenReturn(false);
        Salesperson staff = new Salesperson();
        staff.setId(55L);
        staff.setName("王小花");
        when(salespersonMapper.selectById(55L)).thenReturn(staff);
        Store store = new Store();
        store.setName("杭州一号店");
        when(storeMapper.selectById(72L)).thenReturn(store);
        Merchant merchant = new Merchant();
        merchant.setName("杭州客户");
        when(merchantMapper.selectById(71L)).thenReturn(merchant);

        commissionService.onReported(code, order, item, cycle, now);

        ArgumentCaptor<StaffCommissionRecord> captor = ArgumentCaptor.forClass(StaffCommissionRecord.class);
        verify(recordMapper).insert(captor.capture());
        StaffCommissionRecord row = captor.getValue();
        assertEquals(301L, row.getCycleId());
        assertEquals(995, row.getAmountFen());
        assertEquals("5.00", row.getRate().toPlainString());
        assertEquals(StaffCommissionRecord.STATUS_PENDING, row.getStatus());
        assertEquals(now.plusDays(7), row.getExpectedSettleTime());
        assertEquals("王小花", row.getSalespersonName());
        assertEquals("杭州一号店", row.getStoreName());
        assertEquals("杭州客户", row.getMerchantName());
        assertEquals("BTXXD010002701", row.getUniqueValue());
        assertEquals("271012000002", row.getProductCode());
    }

    @Test
    void existingCycleDoesNotCreateSecondCommission() {
        when(configService.get("100001")).thenReturn(config("1"));
        StaffCommissionRecord existing = new StaffCommissionRecord();
        existing.setCycleId(301L);
        when(recordMapper.selectOne(any())).thenReturn(existing);

        commissionService.onReported(code, order, item, cycle, now);

        verify(recordMapper, never()).insert(any(StaffCommissionRecord.class));
        verify(salespersonMapper, never()).selectById(any());
    }

    @Test
    void payingCommissionBlocksReturn() {
        StaffCommissionRecord row = commission(StaffCommissionRecord.STATUS_PAYING);
        when(recordMapper.selectOne(any())).thenReturn(row);

        assertThrows(ServiceException.class, () -> commissionService.assertReturnAllowed(301L));
    }

    @Test
    void returnBeforePaymentCancelsCommission() {
        StaffCommissionRecord row = commission(StaffCommissionRecord.STATUS_AVAILABLE);
        when(recordMapper.selectOne(any())).thenReturn(row);
        SaleReturnOrder returnOrder = new SaleReturnOrder();
        returnOrder.setId(801L);

        commissionService.onReturned(cycle, returnOrder, false, now);

        assertEquals(StaffCommissionRecord.STATUS_CANCELLED, row.getStatus());
        assertEquals(801L, row.getReturnId());
        verify(recordMapper).updateById(row);
        verify(recoveryMapper, never()).insert(any(StaffCommissionRecovery.class));
    }

    @Test
    void paidReturnCreatesOneOutstandingRecovery() {
        StaffCommissionRecord row = commission(StaffCommissionRecord.STATUS_PAID);
        row.setAmountFen(995);
        when(recordMapper.selectOne(any())).thenReturn(row);
        when(recoveryMapper.selectOne(any())).thenReturn(null);
        SaleReturnOrder returnOrder = new SaleReturnOrder();
        returnOrder.setId(801L);

        commissionService.onReturned(cycle, returnOrder, true, now);

        ArgumentCaptor<StaffCommissionRecovery> captor = ArgumentCaptor.forClass(StaffCommissionRecovery.class);
        verify(recoveryMapper).insert(captor.capture());
        assertEquals(995, captor.getValue().getOutstandingFen());
        assertEquals(StaffCommissionRecovery.STATUS_OPEN, captor.getValue().getStatus());
        assertEquals(StaffCommissionRecord.STATUS_PAID, row.getStatus());
    }

    private StaffCommissionConfig config(String enabled) {
        StaffCommissionConfig config = StaffCommissionConfig.defaults("100001");
        config.setEnabled(enabled);
        return config;
    }

    private StaffCommissionRecord commission(String status) {
        StaffCommissionRecord row = new StaffCommissionRecord();
        row.setId(401L);
        row.setTenantId("100001");
        row.setCycleId(301L);
        row.setSalespersonId(55L);
        row.setStoreId(72L);
        row.setAmountFen(995);
        row.setDeductedFen(0);
        row.setStatus(status);
        return row;
    }
}

package org.dromara.fawrs.commission;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionDeduction;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.mapper.StaffCommissionDeductionMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecoveryMapper;
import org.dromara.fawrs.commission.service.CommissionSettlementService;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class CommissionSettlementServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecord.class);
        TableInfoHelper.initTableInfo(assistant, StaffCommissionRecovery.class);
        TableInfoHelper.initTableInfo(assistant, StaffCommissionDeduction.class);
    }

    @Mock private StaffCommissionRecordMapper recordMapper;
    @Mock private StaffCommissionRecoveryMapper recoveryMapper;
    @Mock private StaffCommissionDeductionMapper deductionMapper;
    @Mock private QrcodeRiskGuard riskGuard;
    @InjectMocks private CommissionSettlementService settlementService;

    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.of(2026, 12, 28, 10, 0);
    }

    @Test
    void duePendingCommissionBecomesAvailable() {
        StaffCommissionRecord row = record(StaffCommissionRecord.STATUS_PENDING, 1000);
        row.setExpectedSettleTime(now.minusMinutes(1));
        when(recordMapper.selectList(any())).thenReturn(List.of(row));
        when(recoveryMapper.selectList(any())).thenReturn(List.of());
        when(riskGuard.isCommissionFrozen("100001", 55L, 72L)).thenReturn(false);

        settlementService.refreshStaff("100001", 55L, now);

        assertEquals(StaffCommissionRecord.STATUS_AVAILABLE, row.getStatus());
        assertEquals(now, row.getAvailableTime());
        verify(recordMapper).updateById(row);
    }

    @Test
    void openRiskFreezeKeepsDueCommissionFrozen() {
        StaffCommissionRecord row = record(StaffCommissionRecord.STATUS_PENDING, 1000);
        row.setExpectedSettleTime(now.minusDays(1));
        when(recordMapper.selectList(any())).thenReturn(List.of(row));
        when(riskGuard.isCommissionFrozen("100001", 55L, 72L)).thenReturn(true);

        settlementService.refreshStaff("100001", 55L, now);

        assertEquals(StaffCommissionRecord.STATUS_FROZEN, row.getStatus());
        verify(recordMapper).updateById(row);
        verify(recoveryMapper, never()).selectList(any());
    }

    @Test
    void releasedFutureCommissionReturnsToPendingInsteadOfAvailable() {
        StaffCommissionRecord row = record(StaffCommissionRecord.STATUS_FROZEN, 1000);
        row.setExpectedSettleTime(now.plusDays(2));
        when(recordMapper.selectList(any())).thenReturn(List.of(row));
        when(riskGuard.isCommissionFrozen("100001", 55L, 72L)).thenReturn(false);

        settlementService.refreshStaff("100001", 55L, now);

        assertEquals(StaffCommissionRecord.STATUS_PENDING, row.getStatus());
        verify(recordMapper).updateById(row);
    }

    @Test
    void availableCommissionAutomaticallyDeductsOldestRecovery() {
        StaffCommissionRecord row = record(StaffCommissionRecord.STATUS_AVAILABLE, 1000);
        row.setDeductedFen(0);
        StaffCommissionRecovery recovery = recovery(500);
        recovery.setId(601L);
        when(recordMapper.selectList(any())).thenReturn(List.of(row));
        when(recoveryMapper.selectList(any())).thenReturn(List.of(recovery));
        when(riskGuard.isCommissionFrozen("100001", 55L, 72L)).thenReturn(false);

        settlementService.refreshStaff("100001", 55L, now);

        ArgumentCaptor<StaffCommissionDeduction> captor = ArgumentCaptor.forClass(StaffCommissionDeduction.class);
        verify(deductionMapper).insert(captor.capture());
        assertEquals(500, captor.getValue().getAmountFen());
        assertEquals(500, row.getDeductedFen());
        assertEquals(0, recovery.getOutstandingFen());
        assertEquals(StaffCommissionRecovery.STATUS_SETTLED, recovery.getStatus());
        verify(recordMapper).updateById(row);
        verify(recoveryMapper).updateById(recovery);
    }

    @Test
    void tenantRefreshLocksRowsBeforeChangingStatusOrDeductions() {
        StaffCommissionRecord row = record(StaffCommissionRecord.STATUS_AVAILABLE, 1000);
        when(recordMapper.selectList(any())).thenReturn(List.of(row));
        when(recoveryMapper.selectList(any())).thenReturn(List.of());
        when(riskGuard.isCommissionFrozen("100001", 55L, 72L)).thenReturn(false);

        settlementService.refreshTenant("100001", now);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<StaffCommissionRecord>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(recordMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().toUpperCase().contains("FOR UPDATE"),
            "企业账期刷新必须锁定佣金行，避免与付款状态更新相互覆盖");
    }

    @Test
    void balanceExcludesPendingAndSubtractsOutstandingRecoveryOnce() {
        StaffCommissionRecord pending = record(StaffCommissionRecord.STATUS_PENDING, 1000);
        StaffCommissionRecord available = record(StaffCommissionRecord.STATUS_AVAILABLE, 1000);
        available.setDeductedFen(200);
        StaffCommissionRecord frozen = record(StaffCommissionRecord.STATUS_FROZEN, 500);
        StaffCommissionRecord paid = record(StaffCommissionRecord.STATUS_PAID, 2000);
        when(recordMapper.selectList(any())).thenReturn(List.of(pending, available, frozen, paid));
        when(recoveryMapper.selectList(any())).thenReturn(List.of(recovery(300)));

        StaffCommissionBalance balance = settlementService.balance("100001", 55L);

        assertEquals(1000, balance.pendingFen());
        assertEquals(800, balance.availableFen());
        assertEquals(500, balance.frozenFen());
        assertEquals(2000, balance.paidFen());
        assertEquals(300, balance.recoveryOutstandingFen());
        assertEquals(500, balance.withdrawableFen());
    }

    @Test
    void offlineRecoveryIsPartialAndIdempotentByRequestNumber() {
        StaffCommissionRecovery recovery = recovery(900);
        StaffCommissionDeduction existing = new StaffCommissionDeduction();
        existing.setRecoveryId(601L);
        existing.setAmountFen(400);
        when(deductionMapper.selectOne(any())).thenReturn(null, existing);
        when(recoveryMapper.selectOne(any())).thenReturn(recovery);

        settlementService.registerOfflineRecovery("100001", 601L, 400, "OFF-REQ-1",
            "WX123", "https://oss/voucher.jpg", "线下微信收回", 9L, "财务", now);

        assertEquals(500, recovery.getOutstandingFen());
        assertEquals(StaffCommissionRecovery.STATUS_PARTIAL, recovery.getStatus());
        verify(deductionMapper).insert(any(StaffCommissionDeduction.class));

        settlementService.registerOfflineRecovery("100001", 601L, 400, "OFF-REQ-1",
            "WX123", null, null, 9L, "财务", now);
        verify(deductionMapper, org.mockito.Mockito.times(1))
            .insert(any(StaffCommissionDeduction.class));
    }

    @Test
    void offlineRecoveryCannotExceedOutstanding() {
        when(deductionMapper.selectOne(any())).thenReturn(null);
        when(recoveryMapper.selectOne(any())).thenReturn(recovery(100));

        assertThrows(ServiceException.class, () -> settlementService.registerOfflineRecovery(
            "100001", 601L, 101, "OFF-REQ-2", null, null, null, null, null, now));
        verify(deductionMapper, never()).insert(any(StaffCommissionDeduction.class));
    }

    private StaffCommissionRecord record(String status, int amount) {
        StaffCommissionRecord row = new StaffCommissionRecord();
        row.setId(401L);
        row.setTenantId("100001");
        row.setCycleId(301L);
        row.setSalespersonId(55L);
        row.setStoreId(72L);
        row.setStatus(status);
        row.setAmountFen(amount);
        row.setDeductedFen(0);
        row.setExpectedSettleTime(now.minusDays(7));
        return row;
    }

    private StaffCommissionRecovery recovery(int outstanding) {
        StaffCommissionRecovery recovery = new StaffCommissionRecovery();
        recovery.setId(601L);
        recovery.setTenantId("100001");
        recovery.setCommissionId(401L);
        recovery.setSalespersonId(55L);
        recovery.setAmountFen(900);
        recovery.setRecoveredFen(900 - outstanding);
        recovery.setOutstandingFen(outstanding);
        recovery.setStatus(outstanding == 0 ? StaffCommissionRecovery.STATUS_SETTLED
            : outstanding == 900 ? StaffCommissionRecovery.STATUS_OPEN
            : StaffCommissionRecovery.STATUS_PARTIAL);
        return recovery;
    }
}

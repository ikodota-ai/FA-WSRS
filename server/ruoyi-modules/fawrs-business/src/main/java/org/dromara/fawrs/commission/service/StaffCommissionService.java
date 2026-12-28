package org.dromara.fawrs.commission.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.mapper.StaffCommissionDeductionMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecoveryMapper;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class StaffCommissionService {

    private final StaffCommissionConfigService configService;
    private final StaffCommissionRecordMapper recordMapper;
    private final StaffCommissionRecoveryMapper recoveryMapper;
    private final StaffCommissionDeductionMapper deductionMapper;
    private final SalespersonMapper salespersonMapper;
    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;
    private final QrcodeRiskGuard riskGuard;

    @Transactional(rollbackFor = Exception.class)
    public void onReported(QrcodeUniqueCode code, SaleOrder order, SaleOrderItem item,
                           QrcodeCodeCycle cycle, LocalDateTime now) {
        if (cycle == null || cycle.getReportSalespersonId() == null) {
            return;
        }
        String tenantId = order.getTenantId();
        StaffCommissionConfig config = configService.get(tenantId);
        if (!"1".equals(config.getEnabled())) {
            return;
        }
        StaffCommissionRecord existing = recordMapper.selectOne(new LambdaQueryWrapper<StaffCommissionRecord>()
            .eq(StaffCommissionRecord::getCycleId, cycle.getId())
            .last("limit 1"));
        if (existing != null) {
            return;
        }

        Long staffId = cycle.getReportSalespersonId();
        Long storeId = cycle.getReportStoreId() == null ? order.getStoreId() : cycle.getReportStoreId();
        Long merchantId = cycle.getReportMerchantId() == null ? order.getMerchantId() : cycle.getReportMerchantId();
        Salesperson staff = salespersonMapper.selectById(staffId);
        Store store = storeId == null ? null : storeMapper.selectById(storeId);
        Merchant merchant = merchantId == null ? null : merchantMapper.selectById(merchantId);
        boolean frozen = riskGuard.isCommissionFrozen(tenantId, staffId, storeId);

        StaffCommissionRecord row = new StaffCommissionRecord();
        row.setTenantId(tenantId);
        row.setCycleId(cycle.getId());
        row.setCodeId(code.getId());
        row.setUniqueValue(code.getUniqueValue());
        row.setOrderId(order.getId());
        row.setOrderItemId(item.getId());
        row.setOrderNo(order.getOrderNo());
        row.setSalespersonId(staffId);
        row.setSalespersonName(staff == null ? cycle.getReportOperatorName() : staff.getName());
        row.setMerchantId(merchantId);
        row.setMerchantName(merchant == null ? null : merchant.getName());
        row.setStoreId(storeId);
        row.setStoreName(store == null ? null : store.getName());
        row.setProductCode(item.getProductCode());
        row.setProductName(item.getProductName());
        row.setColorName(item.getColorName());
        row.setSizeName(item.getSizeName());
        row.setBarcode(item.getBarcode());
        row.setTagPrice(item.getUnitPrice());
        row.setRate(config.getRate());
        row.setAmountFen(CommissionAmountCalculator.calculateFen(item.getUnitPrice(), config.getRate()));
        row.setDeductedFen(0);
        row.setStatus(frozen ? StaffCommissionRecord.STATUS_FROZEN : StaffCommissionRecord.STATUS_PENDING);
        row.setStatusReason(frozen ? "存在未解除的售后风险预警" : null);
        row.setExpectedSettleTime(now.plusDays(config.getSettleDays()));
        row.setCreateTime(now);
        row.setUpdateTime(now);
        recordMapper.insert(row);
    }

    public void assertReturnAllowed(Long cycleId) {
        StaffCommissionRecord row = findByCycle(cycleId);
        if (row != null && StaffCommissionRecord.STATUS_PAYING.equals(row.getStatus())) {
            throw new ServiceException("该商品佣金正在付款或等待微信确认，暂不能退货；请先完成付款对账");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void onReturned(QrcodeCodeCycle cycle, SaleReturnOrder returnOrder,
                           boolean customerRewardPaid, LocalDateTime now) {
        StaffCommissionRecord row = findByCycleForUpdate(cycle.getId());
        if (row == null) {
            return;
        }
        if (StaffCommissionRecord.STATUS_PAYING.equals(row.getStatus())) {
            throw new ServiceException("该商品佣金正在付款或等待微信确认，暂不能退货");
        }
        row.setReturnId(returnOrder.getId());
        row.setReturnTime(now);
        row.setUpdateTime(now);

        if (StaffCommissionRecord.STATUS_PAID.equals(row.getStatus())) {
            createRecoveryIfAbsent(row, returnOrder, now);
        } else if (!StaffCommissionRecord.STATUS_CANCELLED.equals(row.getStatus())) {
            row.setStatus(StaffCommissionRecord.STATUS_CANCELLED);
            row.setCancelTime(now);
            row.setCancelReason("付款前退货，佣金取消");
        }
        recordMapper.updateById(row);
    }

    public StaffCommissionRecord findByCycle(Long cycleId) {
        return recordMapper.selectOne(new LambdaQueryWrapper<StaffCommissionRecord>()
            .eq(StaffCommissionRecord::getCycleId, cycleId)
            .last("limit 1"));
    }

    private StaffCommissionRecord findByCycleForUpdate(Long cycleId) {
        return recordMapper.selectOne(new LambdaQueryWrapper<StaffCommissionRecord>()
            .eq(StaffCommissionRecord::getCycleId, cycleId)
            .last("limit 1 for update"));
    }

    private void createRecoveryIfAbsent(StaffCommissionRecord row, SaleReturnOrder returnOrder,
                                        LocalDateTime now) {
        StaffCommissionRecovery existing = recoveryMapper.selectOne(
            new LambdaQueryWrapper<StaffCommissionRecovery>()
                .eq(StaffCommissionRecovery::getCommissionId, row.getId())
                .last("limit 1"));
        if (existing != null) {
            return;
        }
        StaffCommissionRecovery recovery = new StaffCommissionRecovery();
        recovery.setTenantId(row.getTenantId());
        recovery.setCommissionId(row.getId());
        recovery.setCycleId(row.getCycleId());
        recovery.setSalespersonId(row.getSalespersonId());
        recovery.setReturnId(returnOrder.getId());
        recovery.setAmountFen(row.getAmountFen());
        recovery.setRecoveredFen(0);
        recovery.setOutstandingFen(row.getAmountFen());
        recovery.setStatus(StaffCommissionRecovery.STATUS_OPEN);
        recovery.setCreateTime(now);
        recovery.setUpdateTime(now);
        recoveryMapper.insert(recovery);
    }
}

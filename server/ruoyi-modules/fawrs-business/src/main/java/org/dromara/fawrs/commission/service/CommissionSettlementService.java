package org.dromara.fawrs.commission.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.domain.StaffCommissionDeduction;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffCommissionRecovery;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.mapper.StaffCommissionDeductionMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecoveryMapper;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CommissionSettlementService {

    private final StaffCommissionRecordMapper recordMapper;
    private final StaffCommissionRecoveryMapper recoveryMapper;
    private final StaffCommissionDeductionMapper deductionMapper;
    private final QrcodeRiskGuard riskGuard;

    public List<String> activeTenantIds() {
        return TenantHelper.ignore(recordMapper::selectActiveTenantIds);
    }

    @Transactional(rollbackFor = Exception.class)
    public void refreshTenant(String tenantId, LocalDateTime now) {
        List<StaffCommissionRecord> rows = recordMapper.selectList(activeWrapper(tenantId)
            .last("for update"));
        Map<Long, List<StaffCommissionRecord>> byStaff = new LinkedHashMap<>();
        for (StaffCommissionRecord row : rows) {
            if (row.getSalespersonId() != null) {
                byStaff.computeIfAbsent(row.getSalespersonId(), key -> new ArrayList<>()).add(row);
            }
        }
        for (Map.Entry<Long, List<StaffCommissionRecord>> entry : byStaff.entrySet()) {
            refreshRows(tenantId, entry.getKey(), entry.getValue(), now);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void refreshStaff(String tenantId, Long staffId, LocalDateTime now) {
        List<StaffCommissionRecord> rows = recordMapper.selectList(activeWrapper(tenantId)
            .eq(StaffCommissionRecord::getSalespersonId, staffId)
            .last("for update"));
        refreshRows(tenantId, staffId, rows, now);
    }

    public StaffCommissionBalance balance(String tenantId, Long staffId) {
        List<StaffCommissionRecord> rows = recordMapper.selectList(
            new LambdaQueryWrapper<StaffCommissionRecord>()
                .eq(StaffCommissionRecord::getTenantId, tenantId)
                .eq(StaffCommissionRecord::getSalespersonId, staffId));
        int pending = 0;
        int available = 0;
        int frozen = 0;
        int paying = 0;
        int paid = 0;
        for (StaffCommissionRecord row : rows) {
            int amount = row.getAmountFen() == null ? 0 : row.getAmountFen();
            switch (row.getStatus()) {
                case StaffCommissionRecord.STATUS_PENDING -> pending += amount;
                case StaffCommissionRecord.STATUS_AVAILABLE -> available += row.remainingFen();
                case StaffCommissionRecord.STATUS_FROZEN -> frozen += amount;
                case StaffCommissionRecord.STATUS_PAYING -> paying += amount;
                case StaffCommissionRecord.STATUS_PAID -> paid += amount;
                default -> {
                }
            }
        }
        List<StaffCommissionRecovery> recoveries = recoveryMapper.selectList(openRecoveryWrapper(tenantId, staffId));
        int outstanding = recoveries.stream()
            .mapToInt(row -> row.getOutstandingFen() == null ? 0 : row.getOutstandingFen())
            .sum();
        return new StaffCommissionBalance(pending, available, frozen, paying, paid, outstanding,
            Math.max(0, available - outstanding));
    }

    @Transactional(rollbackFor = Exception.class)
    public void registerOfflineRecovery(String tenantId, Long recoveryId, int amountFen, String requestNo,
                                        String transactionNo, String voucherUrl, String remark,
                                        Long operatorId, String operatorName, LocalDateTime now) {
        if (StringUtils.isBlank(requestNo)) {
            throw new ServiceException("线下追回必须填写请求号以防重复登记");
        }
        if (amountFen <= 0) {
            throw new ServiceException("线下追回金额必须大于 0");
        }
        StaffCommissionRecovery recovery = recoveryMapper.selectOne(
            new LambdaQueryWrapper<StaffCommissionRecovery>()
                .eq(StaffCommissionRecovery::getId, recoveryId)
                .eq(StaffCommissionRecovery::getTenantId, tenantId)
                .last("limit 1 for update"));
        if (recovery == null) {
            throw new ServiceException("追回记录不存在");
        }
        StaffCommissionDeduction existing = deductionMapper.selectOne(
            new LambdaQueryWrapper<StaffCommissionDeduction>()
                .eq(StaffCommissionDeduction::getTenantId, recovery.getTenantId())
                .eq(StaffCommissionDeduction::getRequestNo, requestNo)
                .last("limit 1"));
        if (existing != null) {
            if (!recoveryId.equals(existing.getRecoveryId()) || amountFen != existing.getAmountFen()) {
                throw new ServiceException("请求号已用于其他追回登记，请刷新后重试");
            }
            return;
        }
        if (amountFen > recovery.getOutstandingFen()) {
            throw new ServiceException("登记金额超过未追回金额 " + recovery.getOutstandingFen() + " 分");
        }
        int recovered = recovery.getRecoveredFen() + amountFen;
        int outstanding = recovery.getOutstandingFen() - amountFen;
        recovery.setRecoveredFen(recovered);
        recovery.setOutstandingFen(outstanding);
        recovery.setStatus(outstanding == 0 ? StaffCommissionRecovery.STATUS_SETTLED
            : StaffCommissionRecovery.STATUS_PARTIAL);
        recovery.setUpdateTime(now);
        recoveryMapper.updateById(recovery);

        StaffCommissionDeduction deduction = new StaffCommissionDeduction();
        deduction.setTenantId(recovery.getTenantId());
        deduction.setRecoveryId(recovery.getId());
        deduction.setSalespersonId(recovery.getSalespersonId());
        deduction.setType(StaffCommissionDeduction.TYPE_OFFLINE);
        deduction.setAmountFen(amountFen);
        deduction.setRequestNo(requestNo);
        deduction.setTransactionNo(transactionNo);
        deduction.setVoucherUrl(voucherUrl);
        deduction.setRemark(remark);
        deduction.setOperatorId(operatorId);
        deduction.setOperatorName(operatorName);
        deduction.setCreateTime(now);
        deductionMapper.insert(deduction);
    }

    private void refreshRows(String tenantId, Long staffId, List<StaffCommissionRecord> rows,
                             LocalDateTime now) {
        boolean statusChanged = false;
        for (StaffCommissionRecord row : rows) {
            boolean frozen = riskGuard.isCommissionFrozen(tenantId, staffId, row.getStoreId());
            String oldStatus = row.getStatus();
            if (frozen && !StaffCommissionRecord.STATUS_FROZEN.equals(oldStatus)) {
                row.setStatus(StaffCommissionRecord.STATUS_FROZEN);
                row.setStatusReason("存在未解除的售后风险预警");
            } else if (!frozen && StaffCommissionRecord.STATUS_FROZEN.equals(oldStatus)) {
                if (row.getExpectedSettleTime() != null && !row.getExpectedSettleTime().isAfter(now)) {
                    row.setStatus(StaffCommissionRecord.STATUS_AVAILABLE);
                    row.setAvailableTime(now);
                } else {
                    row.setStatus(StaffCommissionRecord.STATUS_PENDING);
                }
                row.setStatusReason(null);
            } else if (!frozen && StaffCommissionRecord.STATUS_PENDING.equals(oldStatus)
                && row.getExpectedSettleTime() != null
                && !row.getExpectedSettleTime().isAfter(now)) {
                row.setStatus(StaffCommissionRecord.STATUS_AVAILABLE);
                row.setAvailableTime(now);
            }
            row.setUpdateTime(now);
            if (!oldStatus.equals(row.getStatus())) {
                recordMapper.updateById(row);
                statusChanged = true;
            }
        }

        List<StaffCommissionRecord> available = rows.stream()
            .filter(row -> StaffCommissionRecord.STATUS_AVAILABLE.equals(row.getStatus()))
            .toList();
        if (!available.isEmpty()) {
            deductAvailable(tenantId, staffId, available, now);
        }
    }

    private void deductAvailable(String tenantId, Long staffId,
                                 List<StaffCommissionRecord> available, LocalDateTime now) {
        List<StaffCommissionRecovery> recoveries = recoveryMapper.selectList(
            openRecoveryWrapper(tenantId, staffId).last("for update"));
        if (recoveries.isEmpty()) {
            return;
        }
        for (StaffCommissionRecovery recovery : recoveries) {
            for (StaffCommissionRecord commission : available) {
                if (recovery.getOutstandingFen() <= 0) {
                    break;
                }
                int remaining = commission.remainingFen();
                if (remaining <= 0) {
                    continue;
                }
                int amount = Math.min(remaining, recovery.getOutstandingFen());
                commission.setDeductedFen(commission.getDeductedFen() + amount);
                recovery.setRecoveredFen(recovery.getRecoveredFen() + amount);
                recovery.setOutstandingFen(recovery.getOutstandingFen() - amount);
                recovery.setStatus(recovery.getOutstandingFen() == 0
                    ? StaffCommissionRecovery.STATUS_SETTLED : StaffCommissionRecovery.STATUS_PARTIAL);
                recovery.setUpdateTime(now);

                StaffCommissionDeduction deduction = new StaffCommissionDeduction();
                deduction.setTenantId(tenantId);
                deduction.setRecoveryId(recovery.getId());
                deduction.setCommissionId(commission.getId());
                deduction.setSalespersonId(staffId);
                deduction.setType(StaffCommissionDeduction.TYPE_AUTO);
                deduction.setAmountFen(amount);
                deduction.setCreateTime(now);
                deductionMapper.insert(deduction);
            }
        }
        for (StaffCommissionRecord commission : available) {
            recordMapper.updateById(commission);
        }
        for (StaffCommissionRecovery recovery : recoveries) {
            recoveryMapper.updateById(recovery);
        }
    }

    private LambdaQueryWrapper<StaffCommissionRecord> activeWrapper(String tenantId) {
        return new LambdaQueryWrapper<StaffCommissionRecord>()
            .eq(StaffCommissionRecord::getTenantId, tenantId)
            .in(StaffCommissionRecord::getStatus,
                StaffCommissionRecord.STATUS_PENDING,
                StaffCommissionRecord.STATUS_AVAILABLE,
                StaffCommissionRecord.STATUS_FROZEN)
            .orderByAsc(StaffCommissionRecord::getId);
    }

    private LambdaQueryWrapper<StaffCommissionRecovery> openRecoveryWrapper(String tenantId, Long staffId) {
        return new LambdaQueryWrapper<StaffCommissionRecovery>()
            .eq(StaffCommissionRecovery::getTenantId, tenantId)
            .eq(StaffCommissionRecovery::getSalespersonId, staffId)
            .in(StaffCommissionRecovery::getStatus,
                StaffCommissionRecovery.STATUS_OPEN, StaffCommissionRecovery.STATUS_PARTIAL)
            .orderByAsc(StaffCommissionRecovery::getId);
    }

}

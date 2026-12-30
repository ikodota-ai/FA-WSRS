package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.service.StaffCommissionService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 溯源码销售周期：每轮上报、领奖和退货都归属于明确周期。
 */
@Service
@RequiredArgsConstructor
public class QrcodeCycleService {

    private final QrcodeCodeCycleMapper cycleMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final StaffCommissionService commissionService;

    public QrcodeCodeCycle createForReport(QrcodeUniqueCode code, SaleOrder order,
                                           SaleOrderItem item, SaleOrderQrcode link,
                                           ClaimOwnerAssignment owner, LocalDateTime now) {
        QrcodeCodeCycle previous = cycleMapper.selectOne(new LambdaQueryWrapper<QrcodeCodeCycle>()
            .eq(QrcodeCodeCycle::getCodeId, code.getId())
            .orderByDesc(QrcodeCodeCycle::getCycleNo)
            .last("limit 1"));
        int nextNo = previous == null || previous.getCycleNo() == null
            ? 1 : previous.getCycleNo() + 1;

        QrcodeCodeCycle cycle = new QrcodeCodeCycle();
        cycle.setTenantId(order.getTenantId() == null ? code.getTenantId() : order.getTenantId());
        cycle.setCodeId(code.getId());
        cycle.setCycleNo(nextNo);
        cycle.setOrderId(order.getId());
        cycle.setOrderItemId(item.getId());
        cycle.setOrderQrcodeId(link.getId());
        cycle.setStatus(QrcodeCodeCycle.STATUS_REPORTED);
        cycle.setRewardOutcome(QrcodeCodeCycle.REWARD_NONE);
        cycle.setReportSalespersonId(owner == null || owner.salespersonId() == null
            ? code.getClaimSalespersonId() : owner.salespersonId());
        cycle.setReportMerchantId(order.getMerchantId());
        cycle.setReportStoreId(order.getStoreId());
        cycle.setReportOperatorType(code.getReportOperatorType());
        cycle.setReportOperatorId(code.getReportOperatorId());
        cycle.setReportOperatorName(code.getReportOperatorName());
        cycle.setReportTime(now);
        cycle.setBaselineFlag(QrcodeCodeCycle.BASELINE_NO);
        cycle.setCreateTime(now);
        cycle.setUpdateTime(now);
        cycleMapper.insert(cycle);

        codeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getId, code.getId())
            .set(QrcodeUniqueCode::getCurrentCycleId, cycle.getId())
            .set(QrcodeUniqueCode::getUpdateTime, now));
        code.setCurrentCycleId(cycle.getId());
        if (!SaleSubmitOptions.CHANNEL_MALL.equals(order.getBusinessChannel())) {
            commissionService.onReported(code, order, item, cycle, now);
        }
        return cycle;
    }

    public QrcodeCodeCycle requireCurrent(QrcodeUniqueCode code) {
        if (code == null || code.getCurrentCycleId() == null) {
            throw new ServiceException("溯源码销售周期不存在，请联系管理员核对");
        }
        QrcodeCodeCycle cycle = cycleMapper.selectById(code.getCurrentCycleId());
        if (cycle == null || !code.getId().equals(cycle.getCodeId())) {
            throw new ServiceException("溯源码销售周期不存在，请联系管理员核对");
        }
        return cycle;
    }

    public void markClaimed(Long cycleId, LocalDateTime now) {
        cycleMapper.update(null, new LambdaUpdateWrapper<QrcodeCodeCycle>()
            .eq(QrcodeCodeCycle::getId, cycleId)
            .ne(QrcodeCodeCycle::getStatus, QrcodeCodeCycle.STATUS_RETURNED)
            .set(QrcodeCodeCycle::getStatus, QrcodeCodeCycle.STATUS_CLAIMED)
            .set(QrcodeCodeCycle::getRewardOutcome, QrcodeCodeCycle.REWARD_SUCCESS)
            .set(QrcodeCodeCycle::getUpdateTime, now));
    }
}

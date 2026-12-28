package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.commission.service.StaffCommissionService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.risk.service.RiskEvaluationService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnCode;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.mapper.SaleReturnCodeMapper;
import org.dromara.fawrs.sales.service.SaleReturnCodePlanner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 逐码退货：归档当前销售周期并恢复为未上报，历史支付与领取记录保留。
 */
@Service
@RequiredArgsConstructor
public class QrcodeReturnService {

    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeCodeCycleMapper cycleMapper;
    private final QrcodePaymentOrderMapper paymentMapper;
    private final SaleReturnCodeMapper returnCodeMapper;
    private final RiskEvaluationService riskEvaluationService;
    private final StaffCommissionService commissionService;

    @Transactional(rollbackFor = Exception.class)
    public void apply(SaleOrder order, SaleReturnOrder returnOrder,
                      Map<Long, Long> returnItemIdByOrderItem,
                      List<SaleReturnCodePlanner.Selection> selections, LocalDateTime now) {
        for (SaleReturnCodePlanner.Selection selection : selections) {
            QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getId, selection.codeId())
                .last("for update"));
            if (code == null) {
                throw new ServiceException("溯源码不存在：" + selection.uniqueValue());
            }
            QrcodeCodeCycle cycle = cycleMapper.selectById(selection.cycleId());
            validateCycle(order, selection, code, cycle);
            commissionService.assertReturnAllowed(cycle.getId());
            if (StringUtils.isNotBlank(code.getClaimInflightNo())) {
                throw new ServiceException("溯源码奖励正在发放处理中，暂不能退货：" + selection.uniqueValue());
            }
            Long activePayments = paymentMapper.selectCount(new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getCycleId, cycle.getId())
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN));
            if (activePayments != null && activePayments > 0) {
                throw new ServiceException("溯源码奖励正在发放或结果待确认，暂不能退货："
                    + selection.uniqueValue());
            }
            Long successPayments = paymentMapper.selectCount(new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getCycleId, cycle.getId())
                .eq(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_SUCCESS));
            boolean paid = successPayments != null && successPayments > 0;
            QrcodePaymentOrder successPayment = null;
            if (!paid && QrcodeCodeCycle.REWARD_SUCCESS.equals(cycle.getRewardOutcome())) {
                throw new ServiceException("溯源码支付记录不一致，暂不能退货：" + selection.uniqueValue());
            }
            if (paid) {
                successPayment = paymentMapper.selectOne(new LambdaQueryWrapper<QrcodePaymentOrder>()
                    .eq(QrcodePaymentOrder::getCycleId, cycle.getId())
                    .eq(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_SUCCESS)
                    .orderByDesc(QrcodePaymentOrder::getSuccessTime)
                    .orderByDesc(QrcodePaymentOrder::getId)
                    .last("limit 1"));
                if (successPayment == null) {
                    throw new ServiceException("溯源码成功支付记录不存在，暂不能退货："
                        + selection.uniqueValue());
                }
            }
            String rewardOutcome = paid ? QrcodeCodeCycle.REWARD_SUCCESS
                : StringUtils.defaultIfBlank(cycle.getRewardOutcome(), QrcodeCodeCycle.REWARD_NONE);

            int cycleUpdated = cycleMapper.update(null, new LambdaUpdateWrapper<QrcodeCodeCycle>()
                .eq(QrcodeCodeCycle::getId, cycle.getId())
                .ne(QrcodeCodeCycle::getStatus, QrcodeCodeCycle.STATUS_RETURNED)
                .set(QrcodeCodeCycle::getStatus, QrcodeCodeCycle.STATUS_RETURNED)
                .set(QrcodeCodeCycle::getRewardOutcome, rewardOutcome)
                .set(QrcodeCodeCycle::getReturnId, returnOrder.getId())
                .set(QrcodeCodeCycle::getReturnOrderNo, returnOrder.getReturnNo())
                .set(QrcodeCodeCycle::getReturnTime, now)
                .set(QrcodeCodeCycle::getUpdateTime, now));
            if (cycleUpdated == 0) {
                throw new ServiceException("溯源码已退货或状态已变化：" + selection.uniqueValue());
            }

            SaleReturnCode returnCode = new SaleReturnCode();
            returnCode.setTenantId(returnOrder.getTenantId());
            returnCode.setReturnId(returnOrder.getId());
            returnCode.setReturnItemId(returnItemIdByOrderItem.get(selection.orderItemId()));
            returnCode.setOrderId(order.getId());
            returnCode.setOrderItemId(selection.orderItemId());
            returnCode.setCodeId(code.getId());
            returnCode.setCycleId(cycle.getId());
            returnCode.setUniqueValue(selection.uniqueValue());
            returnCode.setCreateTime(now);
            returnCodeMapper.insert(returnCode);

            codeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getId, code.getId())
                .set(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_UNREPORTED)
                .set(QrcodeUniqueCode::getReportOrderNo, null)
                .set(QrcodeUniqueCode::getReportMerchantId, null)
                .set(QrcodeUniqueCode::getReportStoreId, null)
                .set(QrcodeUniqueCode::getReportOperatorType, null)
                .set(QrcodeUniqueCode::getReportOperatorId, null)
                .set(QrcodeUniqueCode::getReportOperatorName, null)
                .set(QrcodeUniqueCode::getReportTime, null)
                .set(QrcodeUniqueCode::getClaimSalespersonId, null)
                .set(QrcodeUniqueCode::getClaimOwnerSource, null)
                .set(QrcodeUniqueCode::getClaimOwnerAssignedBy, null)
                .set(QrcodeUniqueCode::getClaimOwnerAssignedTime, null)
                .set(QrcodeUniqueCode::getClaimUser, null)
                .set(QrcodeUniqueCode::getClaimAmount, null)
                .set(QrcodeUniqueCode::getClaimTime, null)
                .set(QrcodeUniqueCode::getClaimInflightNo, null)
                .set(QrcodeUniqueCode::getClaimBindId, null)
                .set(QrcodeUniqueCode::getReturnFlag, "1")
                .set(QrcodeUniqueCode::getReturnTime, now)
                .set(QrcodeUniqueCode::getReturnOrderNo, returnOrder.getReturnNo())
                .set(QrcodeUniqueCode::getUpdateTime, now));
            if (paid) {
                riskEvaluationService.recordPaidReturn(code, cycle, order, returnOrder,
                    successPayment, now);
            }
            commissionService.onReturned(cycle, returnOrder, paid, now);
        }
    }

    private void validateCycle(SaleOrder order, SaleReturnCodePlanner.Selection selection,
                               QrcodeUniqueCode code, QrcodeCodeCycle cycle) {
        if (cycle == null || !code.getId().equals(cycle.getCodeId())
            || !order.getId().equals(cycle.getOrderId())
            || !selection.orderItemId().equals(cycle.getOrderItemId())) {
            throw new ServiceException("溯源码与原销售单或明细不匹配：" + selection.uniqueValue());
        }
        if (!cycle.getId().equals(code.getCurrentCycleId())) {
            throw new ServiceException("溯源码当前销售周期已变化，请刷新后重试：" + selection.uniqueValue());
        }
        if (QrcodeCodeCycle.STATUS_RETURNED.equals(cycle.getStatus())) {
            throw new ServiceException("该溯源码已经退货：" + selection.uniqueValue());
        }
    }
}

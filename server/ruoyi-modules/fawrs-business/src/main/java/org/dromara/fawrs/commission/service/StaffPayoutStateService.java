package org.dromara.fawrs.commission.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffPayoutAudit;
import org.dromara.fawrs.commission.domain.StaffPayoutItem;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutAuditMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutItemMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.notify.event.CommissionPayoutResultEvent;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class StaffPayoutStateService {

    private final StaffPayoutOrderMapper orderMapper;
    private final StaffPayoutItemMapper itemMapper;
    private final StaffCommissionRecordMapper recordMapper;
    private final StaffPayoutAuditMapper auditMapper;
    private final QrcodeRiskGuard riskGuard;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(rollbackFor = Exception.class)
    public StaffPayoutOrder apply(Long orderId, StaffWxTransferGateway.Result result,
                                  boolean queried, LocalDateTime now) {
        return TenantHelper.ignore(() -> doApply(orderId, result, queried, now));
    }

    private StaffPayoutOrder doApply(Long orderId, StaffWxTransferGateway.Result result,
                                     boolean queried, LocalDateTime now) {
        StaffPayoutOrder order = orderMapper.selectOne(new LambdaQueryWrapper<StaffPayoutOrder>()
            .eq(StaffPayoutOrder::getId, orderId)
            .last("for update"));
        if (order == null) {
            throw new ServiceException("佣金付款单不存在", 404);
        }
        if (StaffPayoutOrder.STATUS_SUCCESS.equals(order.getStatus())
            || StaffPayoutOrder.STATUS_FAILED.equals(order.getStatus())) {
            return order;
        }
        if (result == null || result.state() == null) {
            throw new ServiceException("微信转账结果不能为空");
        }

        if (result.channelOrderNo() != null) {
            order.setChannelOrderNo(StrUtil.maxLength(result.channelOrderNo(), 128));
        }
        if (queried) {
            int count = order.getQueryCount() == null ? 0 : order.getQueryCount();
            order.setQueryCount(count + 1);
            order.setLastQueryTime(now);
        }

        switch (result.state()) {
            case SUCCESS -> markSuccess(order, result, now);
            case FAILED -> markFailed(order, result, now);
            case PENDING -> markPending(order, result, now, false);
            case UNKNOWN -> markPending(order, result, now, true);
            default -> throw new ServiceException("未知的微信转账状态");
        }
        order.setUpdateTime(now);
        orderMapper.updateById(order);
        return order;
    }

    private void markSuccess(StaffPayoutOrder order, StaffWxTransferGateway.Result result,
                              LocalDateTime now) {
        validateSuccessfulIdentity(order, result);
        List<StaffPayoutItem> items = itemMapper.selectList(new LambdaQueryWrapper<StaffPayoutItem>()
            .eq(StaffPayoutItem::getPayoutId, order.getId()));
        int itemAmount = items.stream().mapToInt(StaffPayoutItem::getAmountFen).sum();
        if (items.isEmpty() || itemAmount != order.getAmountFen()) {
            throw new ServiceException("付款单明细不完整，不能确认转账成功");
        }
        List<Long> commissionIds = items.stream().map(StaffPayoutItem::getCommissionId).toList();
        List<StaffCommissionRecord> records = recordMapper.selectList(
            new LambdaQueryWrapper<StaffCommissionRecord>()
                .eq(StaffCommissionRecord::getTenantId, order.getTenantId())
                .in(StaffCommissionRecord::getId, commissionIds)
                .last("for update"));
        if (records.size() != items.size()) {
            throw new ServiceException("部分佣金记录不存在，不能确认转账成功");
        }
        for (StaffCommissionRecord record : records) {
            if (!StaffCommissionRecord.STATUS_PAYING.equals(record.getStatus())) {
                throw new ServiceException("佣金状态已变化，不能重复确认付款：" + record.getId());
            }
            record.setStatus(StaffCommissionRecord.STATUS_PAID);
            record.setPayoutOrderId(order.getId());
            record.setPaidTime(now);
            record.setStatusReason(null);
            record.setUpdateTime(now);
            recordMapper.updateById(record);
        }
        order.setStatus(StaffPayoutOrder.STATUS_SUCCESS);
        order.setSuccessTime(now);
        order.setNextQueryTime(null);
        order.setFailCode(null);
        order.setFailReason(null);
        audit(order, "WX_SUCCESS", "微信商家转账成功", now);
        publishResult(order, "SUCCESS", null);
    }

    private void markFailed(StaffPayoutOrder order, StaffWxTransferGateway.Result result,
                            LocalDateTime now) {
        List<StaffPayoutItem> items = itemMapper.selectList(new LambdaQueryWrapper<StaffPayoutItem>()
            .eq(StaffPayoutItem::getPayoutId, order.getId()));
        List<Long> commissionIds = items.stream().map(StaffPayoutItem::getCommissionId).toList();
        if (!commissionIds.isEmpty()) {
            List<StaffCommissionRecord> records = recordMapper.selectList(
                new LambdaQueryWrapper<StaffCommissionRecord>()
                    .eq(StaffCommissionRecord::getTenantId, order.getTenantId())
                    .in(StaffCommissionRecord::getId, commissionIds)
                    .last("for update"));
            for (StaffCommissionRecord record : records) {
                if (!StaffCommissionRecord.STATUS_PAYING.equals(record.getStatus())) {
                    continue;
                }
                boolean frozen = riskGuard.isCommissionFrozen(order.getTenantId(),
                    record.getSalespersonId(), record.getStoreId());
                record.setStatus(frozen ? StaffCommissionRecord.STATUS_FROZEN
                    : StaffCommissionRecord.STATUS_AVAILABLE);
                record.setStatusReason(frozen ? "存在未解除的售后风险预警" : null);
                if (!frozen && record.getAvailableTime() == null) {
                    record.setAvailableTime(now);
                }
                record.setUpdateTime(now);
                recordMapper.updateById(record);
            }
        }
        order.setStatus(StaffPayoutOrder.STATUS_FAILED);
        order.setFailCode(StrUtil.maxLength(
            result.failCode() == null ? "WX_TRANSFER_FAILED" : result.failCode(), 64));
        order.setFailReason(StrUtil.maxLength(
            result.failReason() == null ? "微信转账失败" : result.failReason(), 500));
        order.setNextQueryTime(null);
        audit(order, "WX_FAILED", order.getFailReason(), now);
        publishResult(order, "FAILED", order.getFailReason());
    }

    private void publishResult(StaffPayoutOrder order, String status, String failReason) {
        if (eventPublisher == null) {
            return;
        }
        eventPublisher.publishEvent(new CommissionPayoutResultEvent(order.getTenantId(),
            order.getId(), order.getPayoutNo(), order.getSalespersonId(),
            order.getSalespersonName(), status, order.getAmountFen(), failReason));
    }

    private void markPending(StaffPayoutOrder order, StaffWxTransferGateway.Result result,
                             LocalDateTime now, boolean unknown) {
        order.setStatus(unknown ? StaffPayoutOrder.STATUS_UNKNOWN : StaffPayoutOrder.STATUS_PROCESSING);
        order.setFailCode(result.failCode() == null ? null
            : StrUtil.maxLength(result.failCode(), 64));
        order.setFailReason(result.failReason() == null ? null
            : StrUtil.maxLength(result.failReason(), 500));
        order.setNextQueryTime(now.plusMinutes(unknown ? 2 : 1));
    }

    private void validateSuccessfulIdentity(StaffPayoutOrder order,
                                             StaffWxTransferGateway.Result result) {
        if (!Objects.equals(result.amountFen(), order.getAmountFen())
            || !Objects.equals(result.appid(), order.getAppid())
            || !Objects.equals(result.mchId(), order.getMchId())) {
            throw new ServiceException("微信转账成功结果的金额、AppID 或商户号与付款单不一致");
        }
    }

    private void audit(StaffPayoutOrder order, String action, String detail, LocalDateTime now) {
        StaffPayoutAudit audit = new StaffPayoutAudit();
        audit.setTenantId(order.getTenantId());
        audit.setPayoutId(order.getId());
        audit.setAction(action);
        audit.setDetail(StrUtil.maxLength(detail, 1000));
        audit.setOperatorId(order.getOperatorId());
        audit.setOperatorName(order.getOperatorName());
        audit.setCreateTime(now);
        auditMapper.insert(audit);
    }
}

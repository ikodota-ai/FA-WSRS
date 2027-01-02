package org.dromara.fawrs.commission.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffCommissionRecord;
import org.dromara.fawrs.commission.domain.StaffPayoutAudit;
import org.dromara.fawrs.commission.domain.StaffPayoutItem;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.domain.StaffReceiveBinding;
import org.dromara.fawrs.commission.dto.CommissionPayoutBody;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.mapper.StaffCommissionRecordMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutAuditMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutItemMapper;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.notify.event.CommissionPayoutResultEvent;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CommissionPayoutService {

    private final StaffPayoutOrderMapper orderMapper;
    private final StaffPayoutItemMapper itemMapper;
    private final StaffCommissionRecordMapper recordMapper;
    private final StaffPayoutAuditMapper auditMapper;
    private final StaffCommissionConfigService configService;
    private final CommissionSettlementService settlementService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(rollbackFor = Exception.class)
    public StaffPayoutOrder createOffline(String tenantId, CommissionPayoutBody body,
                                          Long operatorId, String operatorName, LocalDateTime now) {
        validateBody(body);
        StaffPayoutOrder existing = findRequest(tenantId, body.requestNo());
        if (existing != null) {
            return existing;
        }
        if (!body.channel().startsWith("OFFLINE_")) {
            throw new ServiceException("该接口仅用于登记线下付款");
        }
        assertChannelEnabled(tenantId, body.channel());

        List<StaffCommissionRecord> records = lockSelected(tenantId, body);
        int amount = records.stream().mapToInt(StaffCommissionRecord::remainingFen).sum();
        if (amount <= 0) {
            throw new ServiceException("所选佣金没有可付款金额");
        }
        StaffCommissionBalance balance = settlementService.balance(tenantId, body.salespersonId());
        if (amount > balance.withdrawableFen()) {
            throw new ServiceException("付款金额超过扣除待追回后的可结算余额");
        }

        LocalDateTime paidTime = body.paidTime() == null ? now : body.paidTime();
        StaffPayoutOrder order = newOrder(tenantId, body, amount, operatorId, operatorName, now);
        order.setSalespersonName(records.get(0).getSalespersonName());
        order.setStatus(StaffPayoutOrder.STATUS_SUCCESS);
        order.setRequestTime(paidTime);
        order.setSuccessTime(paidTime);
        order.setTransactionNo(StringUtils.trimToNull(body.transactionNo()));
        order.setVoucherUrl(StringUtils.trimToNull(body.voucherUrl()));
        orderMapper.insert(order);

        for (StaffCommissionRecord record : records) {
            StaffPayoutItem item = new StaffPayoutItem();
            item.setTenantId(tenantId);
            item.setPayoutId(order.getId());
            item.setCommissionId(record.getId());
            item.setAmountFen(record.remainingFen());
            item.setCreateTime(now);
            itemMapper.insert(item);

            record.setStatus(StaffCommissionRecord.STATUS_PAID);
            record.setPayoutOrderId(order.getId());
            record.setPaidTime(paidTime);
            record.setStatusReason(null);
            record.setUpdateTime(now);
            recordMapper.updateById(record);
        }
        audit(order, "OFFLINE_CONFIRMED", "线下付款登记成功，金额 " + amount + " 分",
            operatorId, operatorName, now);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new CommissionPayoutResultEvent(tenantId, order.getId(),
                order.getPayoutNo(), order.getSalespersonId(), order.getSalespersonName(),
                StaffPayoutOrder.STATUS_SUCCESS, order.getAmountFen(), null));
        }
        return order;
    }

    @Transactional(rollbackFor = Exception.class)
    public StaffPayoutOrder prepareWx(String tenantId, CommissionPayoutBody body,
                                      StaffReceiveBinding binding, String appid, String mchId,
                                      Long operatorId, String operatorName, LocalDateTime now) {
        validateBody(body);
        StaffPayoutOrder existing = findRequest(tenantId, body.requestNo());
        if (existing != null) {
            return existing;
        }
        if (!StaffCommissionConfig.CHANNEL_WX_TRANSFER.equals(body.channel())) {
            throw new ServiceException("该接口仅用于微信商家转账");
        }
        assertChannelEnabled(tenantId, body.channel());

        List<StaffCommissionRecord> records = lockSelected(tenantId, body);
        int amount = records.stream().mapToInt(StaffCommissionRecord::remainingFen).sum();
        if (amount <= 0) {
            throw new ServiceException("所选佣金没有可付款金额");
        }
        StaffCommissionBalance balance = settlementService.balance(tenantId, body.salespersonId());
        if (amount > balance.withdrawableFen()) {
            throw new ServiceException("付款金额超过扣除待追回后的可结算余额");
        }

        StaffPayoutOrder order = newOrder(tenantId, body, amount, operatorId, operatorName, now);
        order.setSalespersonName(records.get(0).getSalespersonName());
        order.setStatus(StaffPayoutOrder.STATUS_PROCESSING);
        order.setReceiveBindingId(binding.getId());
        order.setAppid(appid);
        order.setMchId(mchId);
        order.setRequestTime(now);
        order.setNextQueryTime(now.plusMinutes(1));
        orderMapper.insert(order);

        for (StaffCommissionRecord record : records) {
            insertItem(tenantId, order, record, now);
            record.setStatus(StaffCommissionRecord.STATUS_PAYING);
            record.setStatusReason("微信转账处理中");
            record.setUpdateTime(now);
            recordMapper.updateById(record);
        }
        audit(order, "WX_PREPARED", "微信转账单已创建，金额 " + amount + " 分",
            operatorId, operatorName, now);
        return order;
    }

    public StaffPayoutOrder requireOrder(String tenantId, Long payoutId) {
        StaffPayoutOrder order = orderMapper.selectOne(new LambdaQueryWrapper<StaffPayoutOrder>()
            .eq(StaffPayoutOrder::getId, payoutId)
            .eq(StaffPayoutOrder::getTenantId, tenantId)
            .last("limit 1"));
        if (order == null) {
            throw new ServiceException("付款单不存在", 404);
        }
        return order;
    }

    public StaffPayoutOrder requireByPayoutNo(String tenantId, String payoutNo) {
        StaffPayoutOrder order = orderMapper.selectOne(new LambdaQueryWrapper<StaffPayoutOrder>()
            .eq(StaffPayoutOrder::getTenantId, tenantId)
            .eq(StaffPayoutOrder::getPayoutNo, payoutNo)
            .last("limit 1"));
        if (order == null) {
            throw new ServiceException("店员佣金付款单不存在", 404);
        }
        return order;
    }

    private List<StaffCommissionRecord> lockSelected(String tenantId, CommissionPayoutBody body) {
        Set<Long> requestedIds = new HashSet<>(body.commissionIds());
        List<StaffCommissionRecord> records = recordMapper.selectList(
            new LambdaQueryWrapper<StaffCommissionRecord>()
                .eq(StaffCommissionRecord::getTenantId, tenantId)
                .eq(StaffCommissionRecord::getSalespersonId, body.salespersonId())
                .in(StaffCommissionRecord::getId, requestedIds)
                .last("for update"));
        if (records.size() != requestedIds.size()) {
            throw new ServiceException("部分佣金记录不存在或不属于同一店员");
        }
        for (StaffCommissionRecord record : records) {
            if (!StaffCommissionRecord.STATUS_AVAILABLE.equals(record.getStatus())) {
                throw new ServiceException("佣金当前状态不可付款：" + record.getId());
            }
            if (record.remainingFen() <= 0) {
                throw new ServiceException("佣金已全部用于追回抵扣：" + record.getId());
            }
        }
        return records;
    }

    private void validateBody(CommissionPayoutBody body) {
        if (body == null || body.salespersonId() == null) {
            throw new ServiceException("请选择收款店员");
        }
        if (body.commissionIds() == null || body.commissionIds().isEmpty()) {
            throw new ServiceException("请至少选择一条佣金记录");
        }
        if (body.commissionIds().stream().anyMatch(id -> id == null)) {
            throw new ServiceException("佣金记录 ID 不合法");
        }
        if (StringUtils.isAnyBlank(body.channel(), body.requestNo())) {
            throw new ServiceException("付款渠道和请求号不能为空");
        }
    }

    private void assertChannelEnabled(String tenantId, String channel) {
        StaffCommissionConfig config = configService.get(tenantId);
        if (!configService.selectedChannels(config.getChannels()).contains(channel)) {
            throw new ServiceException("该付款渠道未在佣金配置中启用：" + channel);
        }
    }

    public StaffPayoutOrder findRequest(String tenantId, String requestNo) {
        return orderMapper.selectOne(new LambdaQueryWrapper<StaffPayoutOrder>()
            .eq(StaffPayoutOrder::getTenantId, tenantId)
            .eq(StaffPayoutOrder::getRequestNo, requestNo)
            .last("limit 1"));
    }

    private StaffPayoutOrder newOrder(String tenantId, CommissionPayoutBody body, int amount,
                                      Long operatorId, String operatorName, LocalDateTime now) {
        StaffPayoutOrder order = new StaffPayoutOrder();
        order.setTenantId(tenantId);
        order.setPayoutNo("SP" + IdUtil.getSnowflakeNextIdStr());
        order.setRequestNo(body.requestNo());
        order.setSalespersonId(body.salespersonId());
        order.setChannel(body.channel());
        order.setAmountFen(amount);
        order.setQueryCount(0);
        order.setOperatorId(operatorId);
        order.setOperatorName(operatorName);
        order.setRemark(body.remark());
        order.setCreateTime(now);
        order.setUpdateTime(now);
        return order;
    }

    private void insertItem(String tenantId, StaffPayoutOrder order,
                            StaffCommissionRecord record, LocalDateTime now) {
        StaffPayoutItem item = new StaffPayoutItem();
        item.setTenantId(tenantId);
        item.setPayoutId(order.getId());
        item.setCommissionId(record.getId());
        item.setAmountFen(record.remainingFen());
        item.setCreateTime(now);
        itemMapper.insert(item);
    }

    private void audit(StaffPayoutOrder order, String action, String detail,
                       Long operatorId, String operatorName, LocalDateTime now) {
        StaffPayoutAudit audit = new StaffPayoutAudit();
        audit.setTenantId(order.getTenantId());
        audit.setPayoutId(order.getId());
        audit.setAction(action);
        audit.setDetail(detail);
        audit.setOperatorId(operatorId);
        audit.setOperatorName(operatorName);
        audit.setCreateTime(now);
        auditMapper.insert(audit);
    }
}

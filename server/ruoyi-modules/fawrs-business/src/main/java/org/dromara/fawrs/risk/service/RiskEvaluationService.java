package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.risk.domain.QrcodeRiskAction;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.domain.QrcodeRiskEvent;
import org.dromara.fawrs.risk.mapper.QrcodeRiskActionMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskEventMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RiskEvaluationService {

    private final QrcodeRiskEventMapper eventMapper;
    private final QrcodeRiskAlertMapper alertMapper;
    private final QrcodeRiskActionMapper actionMapper;
    private final RiskConfigService configService;
    private final SalespersonMapper salespersonMapper;
    private final MerchantMapper merchantMapper;
    private final StoreMapper storeMapper;

    @Transactional(rollbackFor = Exception.class)
    public void recordPaidReturn(QrcodeUniqueCode code, QrcodeCodeCycle cycle, SaleOrder order,
                                 SaleReturnOrder returnOrder, QrcodePaymentOrder payment,
                                 LocalDateTime now) {
        Long duplicate = eventMapper.selectCount(new LambdaQueryWrapper<QrcodeRiskEvent>()
            .eq(QrcodeRiskEvent::getCycleId, cycle.getId()));
        if (duplicate != null && duplicate > 0) {
            return;
        }
        QrcodeRiskEvent event = new QrcodeRiskEvent();
        event.setTenantId(code.getTenantId());
        event.setCodeId(code.getId());
        event.setCycleId(cycle.getId());
        event.setUniqueValue(code.getUniqueValue());
        event.setStaffId(cycle.getReportSalespersonId());
        event.setStaffName(staffName(cycle.getReportSalespersonId()));
        event.setMerchantId(order.getMerchantId());
        event.setMerchantName(merchantName(order.getMerchantId()));
        event.setStoreId(order.getStoreId());
        event.setStoreName(storeName(order.getStoreId()));
        event.setOrderId(order.getId());
        event.setOrderNo(order.getOrderNo());
        event.setReturnId(returnOrder.getId());
        event.setReturnNo(returnOrder.getReturnNo());
        event.setPaymentId(payment.getId());
        event.setRewardAmountFen(payment.getAmountFen());
        event.setOccurredTime(now);
        event.setCreateTime(now);
        eventMapper.insert(event);

        QrcodeRiskConfig config = configService.get(code.getTenantId());
        evaluate(event, config, QrcodeRiskAlert.TYPE_CODE, code.getId(),
            StringUtils.defaultIfBlank(code.getUniqueValue(), "码#" + code.getId()), now);
        if (event.getStaffId() != null) {
            evaluate(event, config, QrcodeRiskAlert.TYPE_STAFF, event.getStaffId(),
                StringUtils.defaultIfBlank(event.getStaffName(), "店员#" + event.getStaffId()), now);
        }
        if (event.getStoreId() != null) {
            evaluate(event, config, QrcodeRiskAlert.TYPE_STORE, event.getStoreId(),
                StringUtils.defaultIfBlank(event.getStoreName(), "门店#" + event.getStoreId()), now);
        }
    }

    private void evaluate(QrcodeRiskEvent event, QrcodeRiskConfig config, String type,
                          Long targetId, String targetName, LocalDateTime now) {
        if (!RiskPolicy.enabled(config, type)) {
            return;
        }
        QrcodeRiskAlert open = alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getTenantId, event.getTenantId())
            .eq(QrcodeRiskAlert::getType, type)
            .eq(QrcodeRiskAlert::getTargetId, targetId)
            .eq(QrcodeRiskAlert::getStatus, QrcodeRiskAlert.STATUS_OPEN)
            .last("limit 1 for update"));
        if (open != null) {
            assignEvent(event, type, open.getId());
            open.setTriggerCount((open.getTriggerCount() == null ? 0 : open.getTriggerCount()) + 1);
            open.setUpdateTime(now);
            alertMapper.updateById(open);
            audit(event.getTenantId(), open.getId(), event.getId(), "APPEND",
                "新增一次成功领奖后退货", now);
            return;
        }

        QrcodeRiskAlert lastReleased = alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getTenantId, event.getTenantId())
            .eq(QrcodeRiskAlert::getType, type)
            .eq(QrcodeRiskAlert::getTargetId, targetId)
            .eq(QrcodeRiskAlert::getStatus, QrcodeRiskAlert.STATUS_RELEASED)
            .orderByDesc(QrcodeRiskAlert::getReleaseTime)
            .orderByDesc(QrcodeRiskAlert::getId)
            .last("limit 1"));
        LocalDateTime releaseTime = lastReleased == null ? null : lastReleased.getReleaseTime();
        LocalDateTime windowStart = RiskPolicy.windowStart(now,
            RiskPolicy.windowDays(config, type), releaseTime);

        LambdaQueryWrapper<QrcodeRiskEvent> wrapper = new LambdaQueryWrapper<QrcodeRiskEvent>()
            .eq(QrcodeRiskEvent::getTenantId, event.getTenantId());
        applyTarget(wrapper, type, targetId);
        applyUnassigned(wrapper, type);
        if (windowStart != null) {
            wrapper.ge(QrcodeRiskEvent::getOccurredTime, windowStart);
        }
        List<QrcodeRiskEvent> unassigned = eventMapper.selectList(wrapper);
        if (unassigned.size() < RiskPolicy.threshold(config, type)) {
            return;
        }

        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setTenantId(event.getTenantId());
        alert.setType(type);
        alert.setTargetId(targetId);
        alert.setTargetName(targetName);
        alert.setStatus(QrcodeRiskAlert.STATUS_OPEN);
        alert.setOpenKey(event.getTenantId() + ":" + type + ":" + targetId);
        alert.setThresholdCount(RiskPolicy.threshold(config, type));
        alert.setTriggerCount(unassigned.size());
        alert.setWindowStart(windowStart);
        alert.setActions(RiskPolicy.actionsFor(config, type));
        alert.setNotifyChannels(config.getNotifyChannels());
        alert.setCreateTime(now);
        alert.setUpdateTime(now);
        alertMapper.insert(alert);
        for (QrcodeRiskEvent item : unassigned) {
            assignEvent(item, type, alert.getId());
        }
        audit(event.getTenantId(), alert.getId(), event.getId(), "CREATE",
            "达到阈值 " + alert.getThresholdCount() + " 次", now);
    }

    private void applyTarget(LambdaQueryWrapper<QrcodeRiskEvent> wrapper, String type, Long targetId) {
        switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> wrapper.eq(QrcodeRiskEvent::getCodeId, targetId);
            case QrcodeRiskAlert.TYPE_STAFF -> wrapper.eq(QrcodeRiskEvent::getStaffId, targetId);
            case QrcodeRiskAlert.TYPE_STORE -> wrapper.eq(QrcodeRiskEvent::getStoreId, targetId);
            default -> throw new IllegalArgumentException("未知风险维度：" + type);
        }
    }

    private void applyUnassigned(LambdaQueryWrapper<QrcodeRiskEvent> wrapper, String type) {
        switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> wrapper.isNull(QrcodeRiskEvent::getCodeAlertId);
            case QrcodeRiskAlert.TYPE_STAFF -> wrapper.isNull(QrcodeRiskEvent::getStaffAlertId);
            case QrcodeRiskAlert.TYPE_STORE -> wrapper.isNull(QrcodeRiskEvent::getStoreAlertId);
            default -> throw new IllegalArgumentException("未知风险维度：" + type);
        }
    }

    private void assignEvent(QrcodeRiskEvent event, String type, Long alertId) {
        switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> event.setCodeAlertId(alertId);
            case QrcodeRiskAlert.TYPE_STAFF -> event.setStaffAlertId(alertId);
            case QrcodeRiskAlert.TYPE_STORE -> event.setStoreAlertId(alertId);
            default -> throw new IllegalArgumentException("未知风险维度：" + type);
        }
        eventMapper.updateById(event);
    }

    private void audit(String tenantId, Long alertId, Long eventId, String action,
                       String detail, LocalDateTime now) {
        QrcodeRiskAction row = new QrcodeRiskAction();
        row.setTenantId(tenantId);
        row.setAlertId(alertId);
        row.setEventId(eventId);
        row.setAction(action);
        row.setDetail(detail);
        row.setOperatorType("SYSTEM");
        row.setCreateTime(now);
        actionMapper.insert(row);
    }

    private String staffName(Long id) {
        if (id == null) {
            return null;
        }
        Salesperson row = salespersonMapper.selectById(id);
        return row == null ? null : row.getName();
    }

    private String merchantName(Long id) {
        if (id == null) {
            return null;
        }
        Merchant row = merchantMapper.selectById(id);
        return row == null ? null : row.getName();
    }

    private String storeName(Long id) {
        if (id == null) {
            return null;
        }
        Store row = storeMapper.selectById(id);
        return row == null ? null : row.getName();
    }
}

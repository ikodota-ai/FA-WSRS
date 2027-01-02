package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.risk.domain.QrcodeRiskAction;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskDelivery;
import org.dromara.fawrs.risk.domain.QrcodeRiskEvent;
import org.dromara.fawrs.risk.mapper.QrcodeRiskActionMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskDeliveryMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskEventMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RiskQueryService {

    private final QrcodeRiskAlertMapper alertMapper;
    private final QrcodeRiskEventMapper eventMapper;
    private final QrcodeRiskActionMapper actionMapper;
    private final QrcodeRiskDeliveryMapper deliveryMapper;
    private final UserScopeService userScopeService;

    public TableDataInfo<QrcodeRiskAlert> page(String tenantId, String type, String status,
                                                String keyword, String startDate, String endDate,
                                                PageQuery pageQuery) {
        UserScope scope = userScopeService.current();
        if (scope.isEmpty()) {
            return TableDataInfo.build(new Page<>(pageQuery.getPageNum(), pageQuery.getPageSize(), 0));
        }
        LambdaQueryWrapper<QrcodeRiskAlert> wrapper = new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getTenantId, tenantId)
            .eq(StringUtils.isNotBlank(type), QrcodeRiskAlert::getType, type)
            .eq(StringUtils.isNotBlank(status), QrcodeRiskAlert::getStatus, status)
            .like(StringUtils.isNotBlank(keyword), QrcodeRiskAlert::getTargetName, keyword)
            .ge(StringUtils.isNotBlank(startDate), QrcodeRiskAlert::getCreateTime,
                parseStart(startDate))
            .lt(StringUtils.isNotBlank(endDate), QrcodeRiskAlert::getCreateTime,
                parseEnd(endDate))
            .orderByDesc(QrcodeRiskAlert::getId);
        applyScope(wrapper, scope);
        Page<QrcodeRiskAlert> page = alertMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    public Map<String, Object> detail(Long alertId, String tenantId) {
        QrcodeRiskAlert alert = requireAlert(alertId, tenantId);
        List<QrcodeRiskEvent> allEvents = events(alert);
        UserScope scope = userScopeService.current();
        List<QrcodeRiskEvent> visibleEvents = allEvents.stream()
            .filter(event -> scope.all() || scope.storeVisible(
                event.getMerchantId(), event.getStoreId()))
            .toList();
        if (!scope.all() && visibleEvents.isEmpty()) {
            throw new ServiceException("无权查看该风险预警", 403);
        }
        boolean canHandle = scope.all() || (!allEvents.isEmpty() && visibleEvents.size() == allEvents.size());
        return buildDetail(alert, visibleEvents, canHandle);
    }

    /**
     * 已明确分配给当前负责人的预警，不再按其 PC 数据范围裁剪。
     */
    public Map<String, Object> detailForRecipient(Long alertId, String tenantId) {
        QrcodeRiskAlert alert = requireAlert(alertId, tenantId);
        return buildDetail(alert, events(alert), true);
    }

    private Map<String, Object> buildDetail(QrcodeRiskAlert alert, List<QrcodeRiskEvent> visibleEvents,
                                            boolean canHandle) {
        Long alertId = alert.getId();
        List<QrcodeRiskAction> actions = actionMapper.selectList(
            new LambdaQueryWrapper<QrcodeRiskAction>()
                .eq(QrcodeRiskAction::getAlertId, alertId)
                .orderByAsc(QrcodeRiskAction::getId));
        List<QrcodeRiskDelivery> deliveries = deliveryMapper.selectList(
            new LambdaQueryWrapper<QrcodeRiskDelivery>()
                .eq(QrcodeRiskDelivery::getAlertId, alertId)
                .orderByDesc(QrcodeRiskDelivery::getId));
        deliveries.forEach(item -> item.setTarget(maskTarget(item.getChannel(), item.getTarget())));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("alert", alert);
        result.put("events", visibleEvents);
        result.put("actions", actions);
        result.put("deliveries", deliveries);
        result.put("canHandle", canHandle);
        return result;
    }

    public void checkCanHandle(Long alertId, String tenantId) {
        Map<String, Object> detail = detail(alertId, tenantId);
        if (!Boolean.TRUE.equals(detail.get("canHandle"))) {
            throw new ServiceException("该预警包含其他门店数据，仅全部商家权限账号可解除", 403);
        }
    }

    public Map<String, Object> publicDetail(String rawToken) {
        if (StringUtils.isBlank(rawToken)) {
            throw new ServiceException("处理链接无效");
        }
        return TenantHelper.ignore(() -> {
            String hash = new RiskTokenService().hash(rawToken);
            QrcodeRiskAlert alert = alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
                .eq(QrcodeRiskAlert::getTokenHash, hash)
                .last("limit 1"));
            if (alert == null) {
                throw new ServiceException("处理链接无效，请联系管理员");
            }
            LocalDateTime now = LocalDateTime.now();
            boolean released = QrcodeRiskAlert.STATUS_RELEASED.equals(alert.getStatus());
            if (!released && (alert.getTokenExpireTime() == null
                || alert.getTokenExpireTime().isBefore(now))) {
                throw new ServiceException("处理链接已过期，请联系管理员重新生成");
            }
            List<QrcodeRiskEvent> events = TenantHelper.ignore(() -> events(alert));
            List<Map<String, Object>> evidence = events.stream().map(event -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("returnNo", event.getReturnNo());
                row.put("orderNo", event.getOrderNo());
                row.put("uniqueValue", event.getUniqueValue());
                row.put("storeName", event.getStoreName());
                row.put("staffName", event.getStaffName());
                row.put("occurredTime", event.getOccurredTime());
                return row;
            }).toList();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("alert", publicAlertView(alert));
            result.put("events", evidence);
            result.put("released", released);
            return result;
        });
    }

    public QrcodeRiskAlert requireAlert(Long alertId, String tenantId) {
        QrcodeRiskAlert alert = alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getId, alertId)
            .eq(QrcodeRiskAlert::getTenantId, tenantId)
            .last("limit 1"));
        if (alert == null) {
            throw new ServiceException("风险预警不存在", 404);
        }
        return alert;
    }

    private List<QrcodeRiskEvent> events(QrcodeRiskAlert alert) {
        LambdaQueryWrapper<QrcodeRiskEvent> wrapper = new LambdaQueryWrapper<QrcodeRiskEvent>()
            .eq(QrcodeRiskEvent::getTenantId, alert.getTenantId());
        switch (alert.getType()) {
            case QrcodeRiskAlert.TYPE_CODE ->
                wrapper.eq(QrcodeRiskEvent::getCodeAlertId, alert.getId());
            case QrcodeRiskAlert.TYPE_STAFF ->
                wrapper.eq(QrcodeRiskEvent::getStaffAlertId, alert.getId());
            case QrcodeRiskAlert.TYPE_STORE ->
                wrapper.eq(QrcodeRiskEvent::getStoreAlertId, alert.getId());
            default -> throw new ServiceException("未知风险维度");
        }
        wrapper.orderByDesc(QrcodeRiskEvent::getOccurredTime);
        return eventMapper.selectList(wrapper);
    }

    private void applyScope(LambdaQueryWrapper<QrcodeRiskAlert> wrapper, UserScope scope) {
        if (scope.all()) {
            return;
        }
        String merchantIds = scope.merchantIds().stream().map(String::valueOf)
            .reduce((a, b) -> a + "," + b).orElse("");
        String storeIds = scope.storeIds().stream().map(String::valueOf)
            .reduce((a, b) -> a + "," + b).orElse("");
        StringBuilder ownership = new StringBuilder();
        if (StringUtils.isNotBlank(merchantIds)) {
            ownership.append("e.merchant_id in (").append(merchantIds).append(")");
        }
        if (StringUtils.isNotBlank(storeIds)) {
            if (!ownership.isEmpty()) {
                ownership.append(" or ");
            }
            ownership.append("e.store_id in (").append(storeIds).append(")");
        }
        wrapper.exists("select 1 from qrcode_risk_event e where e.tenant_id = qrcode_risk_alert.tenant_id "
            + "and (e.code_alert_id = qrcode_risk_alert.id "
            + "or e.staff_alert_id = qrcode_risk_alert.id "
            + "or e.store_alert_id = qrcode_risk_alert.id) and (" + ownership + ")");
    }

    private Map<String, Object> publicAlertView(QrcodeRiskAlert alert) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("type", alert.getType());
        view.put("targetName", alert.getTargetName());
        view.put("status", alert.getStatus());
        view.put("thresholdCount", alert.getThresholdCount());
        view.put("triggerCount", alert.getTriggerCount());
        view.put("windowStart", alert.getWindowStart());
        view.put("actions", alert.getActions());
        view.put("createTime", alert.getCreateTime());
        view.put("releaseTime", alert.getReleaseTime());
        view.put("releaseReason", alert.getReleaseReason());
        return view;
    }

    private LocalDateTime parseStart(String value) {
        return StringUtils.isBlank(value) ? null : LocalDate.parse(value).atStartOfDay();
    }

    private LocalDateTime parseEnd(String value) {
        return StringUtils.isBlank(value) ? null : LocalDate.parse(value).plusDays(1).atStartOfDay();
    }

    private String maskTarget(String channel, String target) {
        if (StringUtils.isBlank(target)) {
            return target;
        }
        if (QrcodeRiskAlert.CHANNEL_SMS.equals(channel) && target.length() >= 7) {
            return target.substring(0, 3) + "****" + target.substring(target.length() - 4);
        }
        if (target.length() <= 6) {
            return target;
        }
        return target.substring(0, 3) + "***" + target.substring(target.length() - 3);
    }
}

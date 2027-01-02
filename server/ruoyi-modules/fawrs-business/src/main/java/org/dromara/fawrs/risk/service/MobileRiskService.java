package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskDelivery;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskDeliveryMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskRecipientMapper;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MobileRiskService {

    private static final String LIST_PERMISSION = "fawrs:risk:list";
    private static final String HANDLE_PERMISSION = "fawrs:risk:handle";
    private static final String ALL_PERMISSION = "*:*:*";

    private final RiskQueryService queryService;
    private final RiskAlertService alertService;
    private final QrcodeRiskAlertMapper alertMapper;
    private final QrcodeRiskRecipientMapper recipientMapper;
    private final QrcodeRiskDeliveryMapper deliveryMapper;

    public TableDataInfo<QrcodeRiskAlert> page(StoreLoginUser user, String type, String status,
                                                String keyword, String startDate, String endDate,
                                                PageQuery pageQuery) {
        if (hasAnyPermission(user)) {
            return queryService.page(user.getTenantId(), type, status, keyword,
                startDate, endDate, pageQuery);
        }
        List<Long> recipientIds = recipientIds(user);
        if (recipientIds.isEmpty()) {
            throw forbidden();
        }
        List<Long> alertIds = deliveryMapper.selectList(new LambdaQueryWrapper<QrcodeRiskDelivery>()
                .eq(QrcodeRiskDelivery::getTenantId, user.getTenantId())
                .in(QrcodeRiskDelivery::getRecipientId, recipientIds))
            .stream().map(QrcodeRiskDelivery::getAlertId).distinct().toList();
        if (alertIds.isEmpty()) {
            return TableDataInfo.build(new Page<>(pageQuery.getPageNum(), pageQuery.getPageSize(), 0));
        }
        LambdaQueryWrapper<QrcodeRiskAlert> wrapper = new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getTenantId, user.getTenantId())
            .in(QrcodeRiskAlert::getId, alertIds)
            .eq(StringUtils.isNotBlank(type), QrcodeRiskAlert::getType, type)
            .eq(StringUtils.isNotBlank(status), QrcodeRiskAlert::getStatus, status)
            .like(StringUtils.isNotBlank(keyword), QrcodeRiskAlert::getTargetName, keyword)
            .ge(StringUtils.isNotBlank(startDate), QrcodeRiskAlert::getCreateTime, parseStart(startDate))
            .lt(StringUtils.isNotBlank(endDate), QrcodeRiskAlert::getCreateTime, parseEnd(endDate))
            .orderByDesc(QrcodeRiskAlert::getId);
        Page<QrcodeRiskAlert> page = alertMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    public Map<String, Object> detail(StoreLoginUser user, Long alertId) {
        queryService.requireAlert(alertId, user.getTenantId());
        if (assignedToAlert(user, alertId)) {
            return queryService.detailForRecipient(alertId, user.getTenantId());
        }
        if (hasAnyPermission(user)) {
            return queryService.detail(alertId, user.getTenantId());
        }
        throw forbidden();
    }

    public void release(StoreLoginUser user, Long alertId, String reason,
                        HttpServletRequest request, LocalDateTime now) {
        queryService.requireAlert(alertId, user.getTenantId());
        boolean assigned = assignedToAlert(user, alertId);
        if (!assigned) {
            if (!hasPermission(user, HANDLE_PERMISSION)) {
                throw forbidden();
            }
            queryService.checkCanHandle(alertId, user.getTenantId());
        }
        alertService.releaseByAdmin(alertId, user.getTenantId(), reason, user.getUserId(),
            user.getDisplayName(), clientIp(request), request.getHeader("User-Agent"), now);
    }

    private boolean assignedToAlert(StoreLoginUser user, Long alertId) {
        List<Long> recipientIds = recipientIds(user);
        if (recipientIds.isEmpty()) {
            return false;
        }
        Long count = deliveryMapper.selectCount(new LambdaQueryWrapper<QrcodeRiskDelivery>()
            .eq(QrcodeRiskDelivery::getTenantId, user.getTenantId())
            .eq(QrcodeRiskDelivery::getAlertId, alertId)
            .in(QrcodeRiskDelivery::getRecipientId, recipientIds));
        return count != null && count > 0;
    }

    private List<Long> recipientIds(StoreLoginUser user) {
        return recipientMapper.selectList(new LambdaQueryWrapper<QrcodeRiskRecipient>()
                .eq(QrcodeRiskRecipient::getTenantId, user.getTenantId())
                .eq(QrcodeRiskRecipient::getOwnerScope, NotifyOwnerScope.TENANT)
                .eq(QrcodeRiskRecipient::getPrincipalType, NotifyPrincipal.SYS_USER)
                .eq(QrcodeRiskRecipient::getPrincipalId, user.getUserId())
                .eq(QrcodeRiskRecipient::getStatus, "0"))
            .stream().map(QrcodeRiskRecipient::getId).toList();
    }

    private boolean hasAnyPermission(StoreLoginUser user) {
        return hasPermission(user, LIST_PERMISSION) || hasPermission(user, HANDLE_PERMISSION);
    }

    private boolean hasPermission(StoreLoginUser user, String permission) {
        Set<String> permissions = user.getMenuPermission();
        return permissions != null && (permissions.contains(ALL_PERMISSION) || permissions.contains(permission));
    }

    private ServiceException forbidden() {
        return new ServiceException("当前账号不是该预警负责人，也没有风险处理权限", 403);
    }

    private LocalDateTime parseStart(String value) {
        return StringUtils.isBlank(value) ? null : LocalDate.parse(value).atStartOfDay();
    }

    private LocalDateTime parseEnd(String value) {
        return StringUtils.isBlank(value) ? null : LocalDate.parse(value).plusDays(1).atStartOfDay();
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.isNotBlank(forwarded)) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

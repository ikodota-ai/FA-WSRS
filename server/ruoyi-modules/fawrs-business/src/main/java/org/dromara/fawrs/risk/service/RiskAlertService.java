package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.risk.domain.QrcodeRiskAction;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.mapper.QrcodeRiskActionMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RiskAlertService {

    private final QrcodeRiskAlertMapper alertMapper;
    private final QrcodeRiskActionMapper actionMapper;
    private final RiskConfigService configService;
    private final RiskTokenService tokenService;

    @Transactional(rollbackFor = Exception.class)
    public String issueLink(Long alertId, String tenantId, LocalDateTime now) {
        QrcodeRiskAlert alert = requireAlert(alertId, tenantId);
        if (!QrcodeRiskAlert.STATUS_OPEN.equals(alert.getStatus())) {
            throw new ServiceException("预警已解除，无需生成处理链接");
        }
        QrcodeRiskConfig config = configService.get(tenantId);
        String rawToken = tokenService.generate();
        alert.setTokenHash(tokenService.hash(rawToken));
        alert.setTokenExpireTime(now.plusHours(config.getHandleTokenHours()));
        alert.setTokenUsedTime(null);
        alert.setUpdateTime(now);
        alertMapper.updateById(alert);
        audit(alert, "LINK", "生成手机处理链接，旧链接同时失效", "ADMIN",
            null, "系统管理员", null, null, now);
        return rawToken;
    }

    @Transactional(rollbackFor = Exception.class)
    public void releaseByAdmin(Long alertId, String tenantId, String reason,
                               Long operatorId, String operatorName,
                               String ip, String userAgent, LocalDateTime now) {
        QrcodeRiskAlert alert = requireAlert(alertId, tenantId);
        doRelease(alert, reason, "ADMIN", operatorId, operatorName, ip, userAgent, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void releaseByToken(String rawToken, String reason, String ip,
                               String userAgent, LocalDateTime now) {
        String cleanReason = validateReason(reason);
        if (StringUtils.isBlank(rawToken)) {
            throw new ServiceException("处理链接无效或已过期");
        }
        TenantHelper.ignore(() -> {
            QrcodeRiskAlert alert = alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
                .eq(QrcodeRiskAlert::getTokenHash, tokenService.hash(rawToken))
                .last("limit 1 for update"));
            if (alert == null) {
                throw new ServiceException("处理链接无效或已过期，请联系管理员重新生成");
            }
            if (alert.getTokenUsedTime() != null) {
                throw new ServiceException("处理链接已使用，请联系管理员");
            }
            if (alert.getTokenExpireTime() == null || alert.getTokenExpireTime().isBefore(now)) {
                throw new ServiceException("处理链接已过期，请联系管理员重新生成");
            }
            doRelease(alert, cleanReason, "LINK", null, "手机负责人", ip, userAgent, now);
            return null;
        });
    }

    private QrcodeRiskAlert requireAlert(Long alertId, String tenantId) {
        QrcodeRiskAlert alert = alertMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskAlert>()
            .eq(QrcodeRiskAlert::getId, alertId)
            .eq(QrcodeRiskAlert::getTenantId, tenantId)
            .last("limit 1 for update"));
        if (alert == null) {
            throw new ServiceException("风险预警不存在", 404);
        }
        return alert;
    }

    private void doRelease(QrcodeRiskAlert alert, String reason, String source,
                           Long operatorId, String operatorName, String ip,
                           String userAgent, LocalDateTime now) {
        String cleanReason = validateReason(reason);
        if (!QrcodeRiskAlert.STATUS_OPEN.equals(alert.getStatus())) {
            throw new ServiceException("预警已解除，请勿重复操作");
        }
        alert.setStatus(QrcodeRiskAlert.STATUS_RELEASED);
        alert.setOpenKey(null);
        alert.setReleaseTime(now);
        alert.setReleaseReason(cleanReason);
        alert.setReleaseSource(source);
        alert.setReleaseOperatorId(operatorId);
        alert.setReleaseOperatorName(operatorName);
        alert.setReleaseIp(truncate(ip, 64));
        alert.setReleaseUserAgent(truncate(userAgent, 500));
        alert.setUpdateTime(now);
        if ("LINK".equals(source)) {
            alert.setTokenUsedTime(now);
        }
        alertMapper.updateById(alert);
        alertMapper.update(null, Wrappers.<QrcodeRiskAlert>lambdaUpdate()
            .eq(QrcodeRiskAlert::getId, alert.getId())
            .eq(QrcodeRiskAlert::getTenantId, alert.getTenantId())
            .set(QrcodeRiskAlert::getOpenKey, null));
        audit(alert, "RELEASE", "解除原因：" + cleanReason, source,
            operatorId, operatorName, ip, userAgent, now);
    }

    private String validateReason(String reason) {
        String clean = StringUtils.trim(reason);
        if (StringUtils.isBlank(clean)) {
            throw new ServiceException("请填写解除原因");
        }
        if (clean.length() > 500) {
            throw new ServiceException("解除原因不能超过 500 个字");
        }
        return clean;
    }

    private void audit(QrcodeRiskAlert alert, String action, String detail,
                       String operatorType, Long operatorId, String operatorName,
                       String ip, String userAgent, LocalDateTime now) {
        QrcodeRiskAction row = new QrcodeRiskAction();
        row.setTenantId(alert.getTenantId());
        row.setAlertId(alert.getId());
        row.setAction(action);
        row.setDetail(detail);
        row.setOperatorType(operatorType);
        row.setOperatorId(operatorId);
        row.setOperatorName(operatorName);
        row.setIp(truncate(ip, 64));
        row.setUserAgent(truncate(userAgent, 500));
        row.setCreateTime(now);
        actionMapper.insert(row);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}

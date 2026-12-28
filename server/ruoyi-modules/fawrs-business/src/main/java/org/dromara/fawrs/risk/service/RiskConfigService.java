package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.mapper.QrcodeRiskConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RiskConfigService {

    private final QrcodeRiskConfigMapper configMapper;

    public QrcodeRiskConfig get(String tenantId) {
        QrcodeRiskConfig config = configMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskConfig>()
            .eq(QrcodeRiskConfig::getTenantId, tenantId)
            .last("limit 1"));
        return config == null ? QrcodeRiskConfig.defaults(tenantId) : config;
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodeRiskConfig save(String tenantId, QrcodeRiskConfig body) {
        if (body == null) {
            throw new ServiceException("风险规则不能为空");
        }
        QrcodeRiskConfig current = get(tenantId);
        current.setCodeEnabled(normalizeFlag(body.getCodeEnabled(), current.getCodeEnabled()));
        current.setCodeThreshold(valueOr(body.getCodeThreshold(), current.getCodeThreshold()));
        current.setCodeWindowDays(valueOr(body.getCodeWindowDays(), current.getCodeWindowDays()));
        current.setCodeActions(normalizeActions(body.getCodeActions(), current.getCodeActions()));
        current.setStaffEnabled(normalizeFlag(body.getStaffEnabled(), current.getStaffEnabled()));
        current.setStaffThreshold(valueOr(body.getStaffThreshold(), current.getStaffThreshold()));
        current.setStaffWindowDays(valueOr(body.getStaffWindowDays(), current.getStaffWindowDays()));
        current.setStaffActions(normalizeActions(body.getStaffActions(), current.getStaffActions()));
        current.setStoreEnabled(normalizeFlag(body.getStoreEnabled(), current.getStoreEnabled()));
        current.setStoreThreshold(valueOr(body.getStoreThreshold(), current.getStoreThreshold()));
        current.setStoreWindowDays(valueOr(body.getStoreWindowDays(), current.getStoreWindowDays()));
        current.setStoreActions(normalizeActions(body.getStoreActions(), current.getStoreActions()));
        current.setNotifyChannels(normalizeChannels(body.getNotifyChannels(), current.getNotifyChannels()));
        current.setSmsEscalationMinutes(valueOr(body.getSmsEscalationMinutes(),
            current.getSmsEscalationMinutes()));
        current.setHandleTokenHours(valueOr(body.getHandleTokenHours(), current.getHandleTokenHours()));
        RiskPolicy.validate(current);
        current.setUpdateTime(LocalDateTime.now());
        if (current.getId() == null) {
            current.setCreateTime(current.getUpdateTime());
            configMapper.insert(current);
        } else {
            configMapper.updateById(current);
        }
        return current;
    }

    private String normalizeFlag(String value, String fallback) {
        return StringUtils.isBlank(value) ? fallback : value;
    }

    private Integer valueOr(Integer value, Integer fallback) {
        return value == null ? fallback : value;
    }

    private String normalizeActions(String value, String fallback) {
        return value == null ? fallback : String.join(",", RiskPolicy.actions(value));
    }

    private String normalizeChannels(String value, String fallback) {
        String channels = value == null ? fallback : value;
        var selected = RiskPolicy.actions(channels);
        selected.add(QrcodeRiskAlert.CHANNEL_IN_APP);
        return String.join(",", selected);
    }
}

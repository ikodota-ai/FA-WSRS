package org.dromara.fawrs.commission.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.mapper.StaffCommissionConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StaffCommissionConfigService {

    private static final Set<String> CHANNELS = Set.of(
        StaffCommissionConfig.CHANNEL_WX_TRANSFER,
        StaffCommissionConfig.CHANNEL_OFFLINE_WECHAT,
        StaffCommissionConfig.CHANNEL_OFFLINE_ALIPAY,
        StaffCommissionConfig.CHANNEL_OFFLINE_BANK,
        StaffCommissionConfig.CHANNEL_OFFLINE_CASH
    );

    private final StaffCommissionConfigMapper configMapper;

    public StaffCommissionConfig get(String tenantId) {
        StaffCommissionConfig config = configMapper.selectOne(new LambdaQueryWrapper<StaffCommissionConfig>()
            .eq(StaffCommissionConfig::getTenantId, tenantId)
            .last("limit 1"));
        return config == null ? StaffCommissionConfig.defaults(tenantId) : config;
    }

    @Transactional(rollbackFor = Exception.class)
    public StaffCommissionConfig save(String tenantId, StaffCommissionConfig body) {
        if (body == null) {
            throw new ServiceException("佣金配置不能为空");
        }
        StaffCommissionConfig current = get(tenantId);
        current.setEnabled("1".equals(body.getEnabled()) ? "1" : "0");
        current.setRate(normalizeRate(body.getRate() == null ? current.getRate() : body.getRate()));
        current.setSettleDays(body.getSettleDays() == null ? current.getSettleDays() : body.getSettleDays());
        if (current.getSettleDays() == null || current.getSettleDays() < 0 || current.getSettleDays() > 90) {
            throw new ServiceException("账期天数必须在 0～90 之间");
        }
        String channels = body.getChannels() == null ? current.getChannels() : body.getChannels();
        current.setChannels(normalizeChannels(channels));
        if (body.getWxSceneId() != null) {
            current.setWxSceneId(StringUtils.trimToNull(body.getWxSceneId()));
        }
        if (body.getWxSceneReport() != null) {
            current.setWxSceneReport(StringUtils.trimToNull(body.getWxSceneReport()));
        }
        if ("1".equals(current.getEnabled())
            && selectedChannels(current.getChannels()).contains(StaffCommissionConfig.CHANNEL_WX_TRANSFER)
            && StringUtils.isBlank(current.getWxSceneId())) {
            throw new ServiceException("启用微信商家转账前必须填写店员佣金转账场景 ID");
        }
        current.setUpdateTime(LocalDateTime.now());
        if (current.getId() == null) {
            current.setCreateTime(current.getUpdateTime());
            configMapper.insert(current);
        } else {
            configMapper.updateById(current);
        }
        return current;
    }

    public Set<String> selectedChannels(String csv) {
        if (StringUtils.isBlank(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private BigDecimal normalizeRate(BigDecimal rate) {
        if (rate == null || rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ServiceException("佣金比例必须在 0～100 之间");
        }
        if (rate.stripTrailingZeros().scale() > 2) {
            throw new ServiceException("佣金比例最多保留两位小数");
        }
        return rate.setScale(2);
    }

    private String normalizeChannels(String csv) {
        Set<String> selected = selectedChannels(csv);
        if (!CHANNELS.containsAll(selected)) {
            throw new ServiceException("佣金付款渠道包含不支持的值");
        }
        return String.join(",", selected);
    }
}

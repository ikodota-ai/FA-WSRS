package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.mapper.QrcodeRiskRecipientMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RiskRecipientService {

    private static final Set<String> ALLOWED = Set.of(
        QrcodeRiskAlert.CHANNEL_WECOM,
        QrcodeRiskAlert.CHANNEL_WECHAT_MP,
        QrcodeRiskAlert.CHANNEL_SMS
    );

    private final QrcodeRiskRecipientMapper recipientMapper;

    public List<QrcodeRiskRecipient> list(String tenantId) {
        return recipientMapper.selectList(new LambdaQueryWrapper<QrcodeRiskRecipient>()
            .eq(QrcodeRiskRecipient::getTenantId, tenantId)
            .orderByAsc(QrcodeRiskRecipient::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodeRiskRecipient save(String tenantId, QrcodeRiskRecipient body) {
        if (body == null || StringUtils.isBlank(body.getName())) {
            throw new ServiceException("负责人姓名不能为空");
        }
        if (body.getName().length() > 64) {
            throw new ServiceException("负责人姓名不能超过 64 个字");
        }
        Set<String> channels = RiskPolicy.actions(body.getChannels());
        if (channels.isEmpty() || !ALLOWED.containsAll(channels)) {
            throw new ServiceException("请至少选择一种有效的通知渠道");
        }
        requireTarget(channels, QrcodeRiskAlert.CHANNEL_WECOM, body.getWecomUserid(), "企微成员 userid");
        requireTarget(channels, QrcodeRiskAlert.CHANNEL_WECHAT_MP, body.getMpOpenid(), "公众号 openid");
        requireTarget(channels, QrcodeRiskAlert.CHANNEL_SMS, body.getPhone(), "手机号");

        QrcodeRiskRecipient row;
        LocalDateTime now = LocalDateTime.now();
        if (body.getId() == null) {
            row = new QrcodeRiskRecipient();
            row.setTenantId(tenantId);
            row.setCreateTime(now);
        } else {
            row = recipientMapper.selectOne(new LambdaQueryWrapper<QrcodeRiskRecipient>()
                .eq(QrcodeRiskRecipient::getId, body.getId())
                .eq(QrcodeRiskRecipient::getTenantId, tenantId));
            if (row == null) {
                throw new ServiceException("负责人不存在", 404);
            }
        }
        row.setName(StringUtils.trim(body.getName()));
        row.setPhone(StringUtils.trimToNull(body.getPhone()));
        row.setMpOpenid(StringUtils.trimToNull(body.getMpOpenid()));
        row.setWecomUserid(StringUtils.trimToNull(body.getWecomUserid()));
        row.setChannels(String.join(",", channels));
        row.setStatus("1".equals(body.getStatus()) ? "1" : "0");
        row.setUpdateTime(now);
        if (row.getId() == null) {
            recipientMapper.insert(row);
        } else {
            recipientMapper.updateById(row);
        }
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String tenantId, Long id) {
        int deleted = recipientMapper.delete(new LambdaQueryWrapper<QrcodeRiskRecipient>()
            .eq(QrcodeRiskRecipient::getId, id)
            .eq(QrcodeRiskRecipient::getTenantId, tenantId));
        if (deleted == 0) {
            throw new ServiceException("负责人不存在", 404);
        }
    }

    private void requireTarget(Set<String> channels, String channel, String value, String label) {
        if (channels.contains(channel) && StringUtils.isBlank(value)) {
            throw new ServiceException("选择" + channelName(channel) + "时必须填写" + label);
        }
    }

    private String channelName(String channel) {
        return switch (channel) {
            case QrcodeRiskAlert.CHANNEL_WECOM -> "企微通知";
            case QrcodeRiskAlert.CHANNEL_WECHAT_MP -> "公众号通知";
            case QrcodeRiskAlert.CHANNEL_SMS -> "短信通知";
            default -> channel;
        };
    }
}

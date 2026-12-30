package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifySensitive;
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
        QrcodeRiskAlert.CHANNEL_SMS,
        QrcodeRiskAlert.CHANNEL_IN_APP
    );

    private final QrcodeRiskRecipientMapper recipientMapper;
    private final NotifyDirectoryService directoryService;

    public List<QrcodeRiskRecipient> list(String tenantId) {
        List<QrcodeRiskRecipient> rows = recipientMapper.selectList(new LambdaQueryWrapper<QrcodeRiskRecipient>()
            .eq(QrcodeRiskRecipient::getTenantId, tenantId)
            .orderByAsc(QrcodeRiskRecipient::getId));
        rows.forEach(row -> row.setMpOpenid(NotifySensitive.maskOpenid(row.getMpOpenid())));
        return rows;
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
        String principalType = StringUtils.trimToNull(body.getPrincipalType());
        if ((principalType == null) != (body.getPrincipalId() == null)) {
            throw new ServiceException("通知主体类型和 ID 必须同时填写");
        }
        if (principalType != null) {
            var principal = directoryService.resolve(tenantId, principalType, body.getPrincipalId());
            body.setName(principal.name());
            if (StringUtils.isNotBlank(principal.phone())) {
                body.setPhone(principal.phone());
            }
            if (StringUtils.isNotBlank(principal.wecomUserid())) {
                body.setWecomUserid(principal.wecomUserid());
            }
        }
        if (channels.contains(QrcodeRiskAlert.CHANNEL_IN_APP) && principalType == null) {
            throw new ServiceException("站内消息必须绑定系统用户、店员、门店或商家主体");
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
        row.setPrincipalType(principalType);
        row.setPrincipalId(body.getPrincipalId());
        String mpOpenid = StringUtils.trimToNull(body.getMpOpenid());
        if (row.getId() != null && NotifySensitive.isMasked(mpOpenid)) {
            mpOpenid = row.getMpOpenid();
        } else if (row.getId() == null && NotifySensitive.isMasked(mpOpenid)) {
            throw new ServiceException("公众号 openid 格式不正确");
        }
        row.setPhone(StringUtils.trimToNull(body.getPhone()));
        row.setMpOpenid(mpOpenid);
        row.setWecomUserid(StringUtils.trimToNull(body.getWecomUserid()));
        row.setChannels(String.join(",", channels));
        row.setScenes("risk_alert");
        row.setStatus("1".equals(body.getStatus()) ? "1" : "0");
        row.setUpdateTime(now);
        if (row.getId() == null) {
            recipientMapper.insert(row);
        } else {
            recipientMapper.updateById(row);
        }
        row.setMpOpenid(NotifySensitive.maskOpenid(row.getMpOpenid()));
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

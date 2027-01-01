package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.catalog.NotifySceneDefinition;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifySubscriptionService.SceneSelection;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotifyReceiverService {

    private static final Set<String> ALLOWED_CHANNELS = Set.of(
        NotifyLogChannels.IN_APP, NotifyLogChannels.WECOM, NotifyLogChannels.WECHAT_MP,
        NotifyLogChannels.SMS, NotifyLogChannels.MP_SUBSCRIBE);

    private final NotifyReceiverMapper receiverMapper;
    private final NotifyDirectoryService directoryService;
    private final NotifySubscriptionService subscriptionService;
    private final NotifySceneCatalog catalog;

    public List<NotifyReceiver> list(String tenantId) {
        List<NotifyReceiver> rows = TenantHelper.ignore(() -> receiverMapper.selectList(new LambdaQueryWrapper<NotifyReceiver>()
            .eq(NotifyReceiver::getTenantId, tenantId)
            .eq(NotifyReceiver::getOwnerScope, NotifyOwnerScope.TENANT)
            .orderByAsc(NotifyReceiver::getId)));
        rows.forEach(row -> row.setMpOpenid(NotifySensitive.maskOpenid(row.getMpOpenid())));
        return rows;
    }

    public NotifyReceiver save(String tenantId, NotifyReceiver body) {
        if (body == null) {
            throw new ServiceException("接收人不能为空");
        }
        Set<String> channels = parseChannels(body.getChannels());
        if (channels.isEmpty() || !ALLOWED_CHANNELS.containsAll(channels)) {
            throw new ServiceException("请选择有效的通知通道");
        }
        String principalType = StringUtils.trimToNull(body.getPrincipalType());
        Long principalId = body.getPrincipalId();
        if ((principalType == null) != (principalId == null)) {
            throw new ServiceException("通知主体类型和 ID 必须同时填写");
        }
        if (principalType != null) {
            if (!NotifyPrincipal.SYS_USER.equals(principalType)) {
                throw new ServiceException("商家、门店和店员由对应账号自行管理通知偏好，企业不能代为固定订阅");
            }
            NotifyDirectoryService.ResolvedPrincipal principal =
                directoryService.resolve(tenantId, principalType, principalId);
            if (StringUtils.isBlank(body.getName())) {
                body.setName(principal.name());
            }
            if (StringUtils.isNotBlank(principal.phone())) {
                body.setPhone(principal.phone());
            }
            if (StringUtils.isNotBlank(principal.wecomUserid())) {
                body.setWecomUserid(principal.wecomUserid());
            }
        }
        if (StringUtils.isBlank(body.getName())) {
            throw new ServiceException("接收人姓名不能为空");
        }
        if (body.getName().length() > 64) {
            throw new ServiceException("接收人姓名不能超过 64 个字");
        }
        if (channels.contains(NotifyLogChannels.IN_APP) && principalType == null) {
            throw new ServiceException("站内消息必须绑定系统用户、店员、门店或商家主体");
        }
        if (channels.contains(NotifyLogChannels.MP_SUBSCRIBE) && principalType == null) {
            throw new ServiceException("小程序订阅消息必须绑定通知主体");
        }
        requireTarget(channels, NotifyLogChannels.WECOM, body.getWecomUserid(), "企微成员 userid");
        requireTarget(channels, NotifyLogChannels.WECHAT_MP, body.getMpOpenid(), "公众号 openid");
        requireTarget(channels, NotifyLogChannels.SMS, body.getPhone(), "手机号");

        return TenantHelper.ignore(() -> {
            LocalDateTime now = LocalDateTime.now();
            NotifyReceiver row;
            if (body.getId() == null) {
                row = new NotifyReceiver();
                row.setTenantId(tenantId);
                row.setCreateTime(now);
            } else {
                row = receiverMapper.selectOne(new LambdaQueryWrapper<NotifyReceiver>()
                    .eq(NotifyReceiver::getId, body.getId())
                    .eq(NotifyReceiver::getTenantId, tenantId));
                if (row == null) {
                    throw new ServiceException("接收人不存在", 404);
                }
                if (!NotifyOwnerScope.TENANT.equals(row.getOwnerScope())) {
                    throw new ServiceException("该接收人由对应商家、门店或员工自行管理", 403);
                }
            }
            String mpOpenid = StringUtils.trimToNull(body.getMpOpenid());
            if (row.getId() != null && NotifySensitive.isMasked(mpOpenid)) {
                mpOpenid = row.getMpOpenid();
            } else if (row.getId() == null && NotifySensitive.isMasked(mpOpenid)) {
                throw new ServiceException("公众号 openid 格式不正确");
            }
            row.setPrincipalType(principalType);
            row.setPrincipalId(principalId);
            row.setOwnerScope(NotifyOwnerScope.TENANT);
            row.setOwnerId(null);
            row.setName(StringUtils.trim(body.getName()));
            row.setPhone(StringUtils.trimToNull(body.getPhone()));
            row.setMpOpenid(mpOpenid);
            row.setWecomUserid(StringUtils.trimToNull(body.getWecomUserid()));
            row.setChannels(String.join(",", channels));
            row.setScenes(normalizeScenes(body.getScenes()));
            row.setStatus("1".equals(body.getStatus()) ? "1" : "0");
            row.setUpdateTime(now);
            if (row.getId() == null) {
                receiverMapper.insert(row);
            } else {
                receiverMapper.updateById(row);
            }
            syncSceneSubscriptions(row, channels);
            return row;
        });
    }

    public void delete(String tenantId, Long id) {
        TenantHelper.ignore(() -> receiverMapper.delete(new LambdaQueryWrapper<NotifyReceiver>()
            .eq(NotifyReceiver::getId, id)
            .eq(NotifyReceiver::getTenantId, tenantId)
            .eq(NotifyReceiver::getOwnerScope, NotifyOwnerScope.TENANT)));
    }

    private void syncSceneSubscriptions(NotifyReceiver receiver, Set<String> channels) {
        Set<String> selectedScenes = parseSceneCsv(receiver.getScenes());
        boolean active = "0".equals(receiver.getStatus());
        List<SceneSelection> selections = new ArrayList<>();
        for (NotifySceneDefinition definition : catalog.all()) {
            if (!definition.configurable()) {
                continue;
            }
            boolean enabled = active && selectedScenes.contains(definition.scene());
            selections.add(new SceneSelection(definition.scene(), enabled,
                enabled ? new ArrayList<>(channels) : List.of()));
        }
        subscriptionService.replaceSceneSelections(receiver, selections);
    }

    private Set<String> parseSceneCsv(String scenes) {
        if (StringUtils.isBlank(scenes)) {
            return Set.of();
        }
        return Arrays.stream(scenes.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Set<String> parseChannels(String csv) {
        if (StringUtils.isBlank(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String normalizeScenes(String scenes) {
        if (StringUtils.isBlank(scenes)) {
            return "manual";
        }
        return Arrays.stream(scenes.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .distinct()
            .collect(Collectors.joining(","));
    }

    private void requireTarget(Set<String> channels, String channel, String value, String label) {
        if (channels.contains(channel) && StringUtils.isBlank(value)) {
            throw new ServiceException("选择" + channel + "时必须填写" + label);
        }
    }

    public static final class NotifyLogChannels {
        public static final String IN_APP = "IN_APP";
        public static final String WECOM = "WECOM";
        public static final String WECHAT_MP = "WECHAT_MP";
        public static final String SMS = "SMS";
        public static final String MP_SUBSCRIBE = "MP_SUBSCRIBE";

        private NotifyLogChannels() {
        }
    }
}

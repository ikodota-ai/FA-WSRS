package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService.EffectivePolicy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class NotifySceneService {

    private final NotifyReceiverMapper receiverMapper;
    private final NotifyDeliveryService deliveryService;
    private final NotifyService notifyService;
    private final NotifyBotService botService;
    private final NotifySubscriptionService subscriptionService;
    private final NotifyScenePolicyService policyService;

    /**
     * @return true 表示该场景已由新版接收人处理；false 表示调用方继续使用旧回退。
     */
    public boolean sendConfigured(String tenantId, String scene, Map<String, String> params) {
        EffectivePolicy policy = policyService.effective(tenantId, scene);
        if (!policy.enabled()) {
            return true;
        }
        var receivers = TenantHelper.ignore(() -> receiverMapper.selectList(
            new LambdaQueryWrapper<NotifyReceiver>()
                .eq(NotifyReceiver::getTenantId, tenantId)
                .eq(NotifyReceiver::getOwnerScope, NotifyOwnerScope.TENANT)
                .eq(NotifyReceiver::getStatus, "0")));
        String title = title(scene);
        String content = notifyService.renderScene(scene, params);
        String batchNo = IdWorker.getIdStr();
        for (NotifyReceiver receiver : receivers) {
            Set<String> subscribed = subscriptionService.enabledChannels(receiver.getId(), scene);
            Set<String> allowed = policyService.filterChannels(tenantId, scene, subscribed);
            if (!allowed.isEmpty()) {
                deliveryService.deliverChannels(tenantId, receiver, batchNo, title, content,
                    scene, null, null, allowed);
            }
        }
        int bots = 0;
        Set<String> botChannels = policyService.filterChannels(
            tenantId, scene, Set.of("WECOM_BOT"));
        if (botChannels.contains("WECOM_BOT")) {
            bots = botService.sendScene(tenantId, scene, title, content, batchNo);
        }
        return !receivers.isEmpty() || policy.explicit() || bots > 0;
    }

    private String title(String scene) {
        return switch (scene) {
            case "low_balance" -> "余额不足提醒";
            case "arrears" -> "欠费提醒";
            case "recharge_success" -> "充值成功通知";
            case "risk_alert" -> "售后风险预警";
            default -> "系统通知";
        };
    }
}

package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class NotifySceneService {

    private final NotifyReceiverMapper receiverMapper;
    private final NotifyDeliveryService deliveryService;
    private final NotifyService notifyService;
    private final NotifyBotService botService;

    /**
     * @return true 表示该场景已由新版接收人处理；false 表示调用方继续使用旧回退。
     */
    public boolean sendConfigured(String tenantId, String scene, Map<String, String> params) {
        var receivers = TenantHelper.ignore(() -> receiverMapper.selectList(
            new LambdaQueryWrapper<NotifyReceiver>()
                .eq(NotifyReceiver::getTenantId, tenantId)
                .eq(NotifyReceiver::getStatus, "0")));
        var matched = receivers.stream()
            .filter(receiver -> Arrays.stream(receiver.getScenes() == null
                    ? new String[0] : receiver.getScenes().split(","))
                .map(String::trim).anyMatch(scene::equals))
            .toList();
        String title = title(scene);
        String content = notifyService.renderScene(scene, params);
        String batchNo = IdWorker.getIdStr();
        for (NotifyReceiver receiver : matched) {
            deliveryService.deliver(tenantId, receiver, batchNo, title, content, scene, null, null);
        }
        int bots = botService.sendScene(tenantId, scene, title, content, batchNo);
        return !matched.isEmpty() || bots > 0;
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

package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
@Component
@RequiredArgsConstructor
public class DemoShowcaseNotifications {

    private static final long RECEIVER_BASE = 9904290000L;
    private static final long BOT_ID = 9904291001L;
    private static final long TEMPLATE_ID = 9904292001L;
    private static final long BINDING_BASE = 9904293000L;
    private static final long QUOTA_BASE = 9904294000L;
    private static final long LOG_BASE = 9904295000L;

    private final DemoShowcaseDb db;

    public void seed(DemoShowcaseOrganization.OrgContext org) {
        LocalDateTime now = LocalDateTime.now();
        ensureReceiver(org.employees().get("ops"), "运营小助手", "13800003001", "IN_APP,WECOM,WECOM_BOT", 1, now);
        ensureReceiver(org.employees().get("finance"), "财务小管家", "13800003002", "IN_APP,SMS", 2, now);
        ensureReceiver(org.employees().get("warehouse"), "仓管小王", "13800003003", "IN_APP,MP_SUBSCRIBE", 3, now);
        ensureReceiver("SALESPERSON", org.staff().get(0), DemoShowcaseOrganization.STAFF_NAMES.get(0),
            "13800003004", "IN_APP,MP_SUBSCRIBE", 4, now);

        db.update("insert ignore into notify_bot (id, tenant_id, name, webhook_cipher, scenes, status, "
                + "create_time, update_time) values (?, ?, ?, ?, ?, '0', ?, ?)",
            BOT_ID, DemoShowcaseDb.TENANT_ID, "演示风险群机器人", "DEMO_NOT_CONFIGURED",
            "risk_alert,low_balance,arrears", now, now);
        db.update("insert ignore into notify_mp_template (id, tenant_id, scene, template_id, page, title_key, "
                + "content_key, time_key, status, create_time, update_time) values (?, ?, ?, ?, ?, ?, ?, ?, '0', ?, ?)",
            TEMPLATE_ID, DemoShowcaseDb.TENANT_ID, "risk_alert", "DEMO_SUBSCRIBE_TEMPLATE",
            "pages/workbench/index", "thing1", "thing2", "time3", now, now);

        for (int i = 0; i < 2; i++) {
            long bindingId = BINDING_BASE + i + 1;
            long principalId = i == 0 ? org.employees().get("warehouse") : org.staff().get(0);
            String principalType = i == 0 ? "SYS_USER" : "SALESPERSON";
            db.update("insert ignore into notify_wx_binding (id, tenant_id, principal_type, principal_id, appid, "
                    + "openid_cipher, openid_hash, status, create_time, update_time) "
                    + "values (?, ?, ?, ?, ?, ?, ?, '0', ?, ?)",
                bindingId, DemoShowcaseDb.TENANT_ID, principalType, principalId, "wx_demo_miniapp",
                "DEMO_OPENID_CIPHER", hash(i + 1), now, now);
            db.update("update notify_wx_binding set principal_type = ?, principal_id = ?, update_time = ? where id = ?",
                principalType, principalId, now, bindingId);
            db.insert("notify_subscribe_quota", QUOTA_BASE + i, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "binding_id", bindingId, "scene", "risk_alert",
                "template_id", "DEMO_SUBSCRIBE_TEMPLATE", "remaining", 3 + i,
                "create_time", now, "update_time", now));
        }

        String[] scenes = {"risk_alert", "low_balance", "recharge_success", "arrears", "commission_settled"};
        String[] channels = {"IN_APP", "WECOM", "SMS", "MP_SUBSCRIBE", "WECOM_BOT"};
        for (int i = 0; i < 15; i++) {
            String scene = scenes[i % scenes.length];
            String channel = channels[i % channels.length];
            boolean success = i % 6 != 5;
            long principalId = i % 3 == 0 ? org.employees().get("ops")
                : i % 3 == 1 ? org.employees().get("finance") : org.employees().get("warehouse");
            db.insert("notify_log", LOG_BASE + i, DemoShowcaseDb.row(
                "batch_no", "DEMO-NOTIFY-" + (i / 5 + 1),
                "tenant_id", DemoShowcaseDb.TENANT_ID, "scene", scene, "channel", channel,
                "target", channel.equals("SMS") ? "138****3001" : "demo-target",
                "principal_type", "SYS_USER", "principal_id", principalId,
                "recipient_name", i % 2 == 0 ? "运营小助手" : "财务小管家",
                "title", title(scene), "content", content(scene), "biz_type", "DEMO",
                "biz_id", String.valueOf(9904240000L + i), "link", "/fawrs/risk/center",
                "read_time", success && i % 2 == 0 ? now.minusHours(i + 1) : null,
                "template_code", "DEMO_TEMPLATE", "params", "{\"demo\":true}",
                "status", success ? "0" : "1",
                "error", success ? null : "演示通道未配置真实凭证，发送失败（不影响站内消息）",
                "retry_count", success ? 0 : 1, "create_time", now.minusHours(i * 3L + 1),
                "update_time", now.minusHours(i * 3L)));
        }
    }

    private void ensureReceiver(long principalId, String name, String phone, String channels, int index,
                                LocalDateTime now) {
        ensureReceiver("SYS_USER", principalId, name, phone, channels, index, now);
    }

    private void ensureReceiver(String principalType, long principalId, String name, String phone,
                                String channels, int index, LocalDateTime now) {
        long id = RECEIVER_BASE + index;
        db.update("insert ignore into notify_receiver (id, tenant_id, principal_type, principal_id, name, phone, "
                + "wecom_userid, channels, scenes, status, create_time, update_time) "
                + "values (?, ?, ?, ?, ?, ?, ?, ?, 'risk_alert', '0', ?, ?)",
            id, DemoShowcaseDb.TENANT_ID, principalType, principalId, name, phone,
            "demo_" + index, channels, now, now);
        db.update("update notify_receiver set principal_type = ?, principal_id = ?, name = ?, phone = ?, "
                + "channels = ?, update_time = ? where id = ?",
            principalType, principalId, name, phone, channels, now, id);
    }

    private String title(String scene) {
        return switch (scene) {
            case "risk_alert" -> "售后风险预警";
            case "low_balance" -> "余额不足提醒";
            case "recharge_success" -> "充值成功通知";
            case "arrears" -> "欠费提醒";
            default -> "佣金结算通知";
        };
    }

    private String content(String scene) {
        return switch (scene) {
            case "risk_alert" -> "员工陈倩近 30 天退货次数达到预警阈值，请及时核实。";
            case "low_balance" -> "当前可上报商品数量低于提醒阈值，请及时充值。";
            case "recharge_success" -> "演示充值 1000 件已到账。";
            case "arrears" -> "账户已使用欠费额度，请尽快处理。";
            default -> "本期演示佣金已完成结算，可在佣金中心查看。";
        };
    }

    private String hash(int seed) {
        return String.format("%064x", 0x6b000000L + seed);
    }
}

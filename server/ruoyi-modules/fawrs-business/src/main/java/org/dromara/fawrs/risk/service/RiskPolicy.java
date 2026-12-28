package org.dromara.fawrs.risk.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

public final class RiskPolicy {

    private static final Set<String> CHANNELS = Set.of(
        QrcodeRiskAlert.CHANNEL_IN_APP,
        QrcodeRiskAlert.CHANNEL_WECOM,
        QrcodeRiskAlert.CHANNEL_WECHAT_MP,
        QrcodeRiskAlert.CHANNEL_SMS
    );

    private RiskPolicy() {
    }

    public static Set<String> actions(String csv) {
        if (StringUtils.isBlank(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public static String csv(Set<String> actions) {
        return String.join(",", actions);
    }

    public static String actionsFor(QrcodeRiskConfig config, String type) {
        return switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> config.getCodeActions();
            case QrcodeRiskAlert.TYPE_STAFF -> config.getStaffActions();
            case QrcodeRiskAlert.TYPE_STORE -> config.getStoreActions();
            default -> throw new ServiceException("未知风险维度：" + type);
        };
    }

    public static boolean enabled(QrcodeRiskConfig config, String type) {
        return "1".equals(switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> config.getCodeEnabled();
            case QrcodeRiskAlert.TYPE_STAFF -> config.getStaffEnabled();
            case QrcodeRiskAlert.TYPE_STORE -> config.getStoreEnabled();
            default -> throw new ServiceException("未知风险维度：" + type);
        });
    }

    public static int threshold(QrcodeRiskConfig config, String type) {
        return switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> config.getCodeThreshold();
            case QrcodeRiskAlert.TYPE_STAFF -> config.getStaffThreshold();
            case QrcodeRiskAlert.TYPE_STORE -> config.getStoreThreshold();
            default -> throw new ServiceException("未知风险维度：" + type);
        };
    }

    public static int windowDays(QrcodeRiskConfig config, String type) {
        return switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> config.getCodeWindowDays();
            case QrcodeRiskAlert.TYPE_STAFF -> config.getStaffWindowDays();
            case QrcodeRiskAlert.TYPE_STORE -> config.getStoreWindowDays();
            default -> throw new ServiceException("未知风险维度：" + type);
        };
    }

    public static void validate(QrcodeRiskConfig config) {
        checkEnabled(config.getCodeEnabled(), "码风险");
        checkEnabled(config.getStaffEnabled(), "店员风险");
        checkEnabled(config.getStoreEnabled(), "门店风险");
        checkThreshold(config.getCodeThreshold(), "码风险");
        checkThreshold(config.getStaffThreshold(), "店员风险");
        checkThreshold(config.getStoreThreshold(), "门店风险");
        checkWindow(config.getCodeWindowDays(), "码风险");
        checkWindow(config.getStaffWindowDays(), "店员风险");
        checkWindow(config.getStoreWindowDays(), "门店风险");
        validateActions(config.getCodeActions(), "码风险", Set.of(
            QrcodeRiskAlert.ACTION_NOTIFY, QrcodeRiskAlert.ACTION_FREEZE_CODE_CLAIM));
        validateActions(config.getStaffActions(), "店员风险", Set.of(
            QrcodeRiskAlert.ACTION_NOTIFY, QrcodeRiskAlert.ACTION_FREEZE_STAFF_COMMISSION,
            QrcodeRiskAlert.ACTION_BLOCK_NEW_CLAIMS));
        validateActions(config.getStoreActions(), "门店风险", Set.of(
            QrcodeRiskAlert.ACTION_NOTIFY, QrcodeRiskAlert.ACTION_FREEZE_STAFF_COMMISSION));
        if (config.getSmsEscalationMinutes() == null
            || config.getSmsEscalationMinutes() < 0 || config.getSmsEscalationMinutes() > 1440) {
            throw new ServiceException("短信升级分钟数必须在 0–1440 之间");
        }
        if (config.getHandleTokenHours() == null
            || config.getHandleTokenHours() < 1 || config.getHandleTokenHours() > 168) {
            throw new ServiceException("手机处理链接有效时长必须在 1–168 小时之间");
        }
        Set<String> channels = actions(config.getNotifyChannels());
        if (!channels.contains(QrcodeRiskAlert.CHANNEL_IN_APP)) {
            throw new ServiceException("站内风险中心为必选通知通道");
        }
        if (!CHANNELS.containsAll(channels)) {
            throw new ServiceException("通知通道包含不支持的值");
        }
    }

    public static LocalDateTime windowStart(LocalDateTime now, int days, LocalDateTime lastRelease) {
        return windowStart(now, days, lastRelease, null);
    }

    public static LocalDateTime windowStart(LocalDateTime now, int days, LocalDateTime lastRelease,
                                            LocalDateTime earliest) {
        LocalDateTime start = days > 0 ? now.minusDays(days) : earliest;
        if (lastRelease != null && (start == null || lastRelease.isAfter(start))) {
            return lastRelease;
        }
        return start;
    }

    private static void validateActions(String csv, String label, Set<String> allowed) {
        Set<String> selected = actions(csv);
        if (!allowed.containsAll(selected)) {
            throw new ServiceException(label + "动作包含不支持的值");
        }
    }

    private static void checkEnabled(String value, String label) {
        if (!"0".equals(value) && !"1".equals(value)) {
            throw new ServiceException(label + "启用状态不合法");
        }
    }

    private static void checkThreshold(Integer value, String label) {
        if (value == null || value < 1 || value > 100) {
            throw new ServiceException(label + "阈值必须在 1–100 之间");
        }
    }

    private static void checkWindow(Integer value, String label) {
        if (value == null || value < 0 || value > 365) {
            throw new ServiceException(label + "统计窗口必须在 0–365 天之间");
        }
    }
}

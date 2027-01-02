package org.dromara.fawrs.wechatopen.service;

import java.util.List;
import java.util.Locale;

public enum MobileTemplate {

    TAG_WORKSHOP("吊牌工坊", "冷灰白、墨黑与信号橙，适合门店和商品作业"),
    NIGHT_FULFILLMENT("夜间履约舱", "深墨绿与荧光黄绿，适合仓库履约"),
    SOFT_RETAIL("柔光零售", "蓝紫渐变与大圆角，风格轻盈亲和");

    private final String label;
    private final String description;

    MobileTemplate(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String value() {
        return name();
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public static final MobileTemplate DEFAULT = TAG_WORKSHOP;

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT.value();
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT)).value();
        } catch (IllegalArgumentException ex) {
            return DEFAULT.value();
        }
    }

    public static List<Option> options() {
        return List.of(values()).stream()
            .map(item -> new Option(item.value(), item.label(), item.description()))
            .toList();
    }

    public record Option(String value, String label, String description) {
    }
}
